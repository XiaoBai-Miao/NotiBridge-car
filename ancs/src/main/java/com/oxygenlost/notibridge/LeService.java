package com.oxygenlost.notibridge;

import android.annotation.TargetApi;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.os.ParcelUuid;
import android.content.SharedPreferences;
import android.content.Context;
import android.content.Intent;
import android.os.Binder;
import android.os.Build;
import android.os.IBinder;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import androidx.core.app.NotificationCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.io.BufferedReader;
import java.io.InputStreamReader;

import com.oxygenlost.notibridge.dataprocess.DataHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.Map;
import java.util.HashMap;

/**
 * 负责扫描和连接gatt,并处理ANCS　response
 */
public class LeService extends Service {
    //TAG
    private static final String TAG = Constants.AUTHOR + "LeService";

    /** Live instance so KeepAliveReceiver can request an immediate reconnect check. */
    private static volatile LeService sInstance;
    /** Set by CarStatusActivity when the user deliberately stops the service. */
    private static volatile boolean sExplicitStop = false;

    public static boolean isForceAudioDevice(Context context) {
        return context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(Constants.PREF_FORCE_AUDIO_DEVICE, false);
    }

    public static void setForceAudioDevice(Context context, boolean enabled) {
        context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(Constants.PREF_FORCE_AUDIO_DEVICE, enabled).apply();
    }

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private int mReconnectAttempt = 0;
    private volatile boolean mConnecting = false;
    private static final long[] RECONNECT_DELAYS = {3000L, 6000L, 12000L, 20000L, 30000L};
    private boolean mReceiverRegistered = false;

    private LocalBroadcastManager mLocalBroadcastManager;

    //自定义binder，用于service绑定activity之后为activity提供操作service的接口
    private LocalBinder mBinder = new LocalBinder();


    //bluetooth
    private BluetoothManager mBluetoothManager;
    private BluetoothAdapter mBluetoothAdapter;
    private BluetoothLeScanner mBluetoothLeScanner;

    private BluetoothDevice mIphoneDevice;
    private BluetoothGatt mConnectedGatt;
    private BluetoothGattService mANCSService;
    private BluetoothGattCharacteristic mNotificationSourceChar;
    private BluetoothGattCharacteristic mPointControlChar;
    private BluetoothGattCharacteristic mDataSourceChar;

    //scanned devices list
    private List<BluetoothDevice> mScannedDevices = new ArrayList<>();
    // last broadcast name per address (to re-notify when the name arrives)
    private Map<String, String> mDeviceNames = new HashMap<>();

    private boolean isAncsReady = false;
    // Last GATT connection status reported by the stack (0 = success, 133 = timeout/occupied)
    private volatile int mLastGattStatus = 0;
    private volatile String mLastGattDeviceAddress = null;
    /** If ANCS was routed to the BLE identity, fall back to the originally selected address. */
    private volatile String mFallbackAncsAddress = null;

    //device scan callback interface
    public interface OnDeviceScannedListener {
        void onDeviceScanned(String deviceName, String deviceAddress);
    }
    private OnDeviceScannedListener mDeviceScannedListener;

    //log constants
    private static final String BLUETOOTH_NOT_ENABLED = "bluetooth not support";
    private static final String BLUETOOTH_ENABLED = "bluetooth adpter enabled";

    //callback
    private LocalScanCallBack mScanCallback = new LocalScanCallBack();
    private LocalBluetoothGattCallback mGattCallback = new LocalBluetoothGattCallback();

    //data source respose packet handler
    private DataHandler mDataHandler;
    private Map<Integer, DataHandler> mDataHandlers = new HashMap<>(); // Changed to Map
    // category name per notification id (for the floating overlay)
    private Map<Integer, String> mCategories = new HashMap<>();

    //data
    private byte[] uid = new byte[4];

    //broadcast
    private Intent mNotificationIntent;
    private Intent mDataIntent;
    private Intent mStateIntent;
    private Intent mDeviceFoundIntent;

    @Override
    public IBinder onBind(Intent intent) {
        Log.d(TAG, "service onBind");
        return mBinder;
    }

    @Override
    public void onCreate() {
        Log.d(TAG, "service onCreate");
        sInstance = this;
        sExplicitStop = false;

        mLocalBroadcastManager = LocalBroadcastManager.getInstance(this);

        // Create Notification Channel for Android O and above
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    Constants.NOTIFICATION_CHANNEL_ID,
                    Constants.NOTIFICATION_CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_LOW // Use IMPORTANCE_LOW for less intrusive notification
            );
            NotificationManager notificationManager = getSystemService(NotificationManager.class);
            if (notificationManager != null) {
                notificationManager.createNotificationChannel(channel);
            }
        }

        // Start Foreground Service with a status-aware notification
        startForeground(Constants.NOTIFICATION_ID, buildForegroundNotification());

        // Keep-alive: partial WakeLock + 30s AlarmManager heartbeat
        KeepAliveManager.acquireWakeLock(this);
        KeepAliveManager.scheduleHeartbeat(this);
        registerBluetoothStateReceiver();

        //init bluetoothadapter.api 18 above
        mBluetoothManager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        mBluetoothAdapter = mBluetoothManager.getAdapter();

        //bluetooth is enabled or not
        if (mBluetoothAdapter != null) {
            Log.d(TAG, BLUETOOTH_ENABLED);
        } else {
            Log.d(TAG, BLUETOOTH_NOT_ENABLED);
        }

        //data source 解析类
        mDataHandler = new DataHandler();
        //广播intent
        mNotificationIntent = new Intent();
        mNotificationIntent.setAction(Constants.ACTION_NOTIFICATION_SOURCE);
        mDataIntent = new Intent();
        mDataIntent.setAction(Constants.ACTION_DATA_SOURCE);
        mStateIntent = new Intent();
        mStateIntent.setAction(Constants.ACTION_STATE_INFO);
        mDeviceFoundIntent = new Intent();
        mDeviceFoundIntent.setAction(Constants.ACTION_DEVICE_FOUND);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.d(TAG, "service onStartCommand");
        sExplicitStop = false;
        KeepAliveManager.acquireWakeLock(this);
        KeepAliveManager.scheduleHeartbeat(this);
        updateForegroundNotification();
        // Schedule an immediate reconnect attempt (with exponential backoff on failure)
        scheduleReconnect(0L);
        return START_STICKY; // Service will be recreated if killed
    }

    @Override
    public void onDestroy() {
        Log.d(TAG, "service onDestroy");
        mHandler.removeCallbacksAndMessages(null);
        unregisterBluetoothStateReceiver();
        KeepAliveManager.releaseWakeLock();
        if (sInstance == this) sInstance = null;
        stopForeground(true); // Remove notification when service is destroyed
        if (mConnectedGatt != null) {
            mConnectedGatt.close();
            mConnectedGatt = null;
        }
        if (mBluetoothAdapter != null) {
            mBluetoothAdapter = null;
        }
        // Auto-restart unless the user explicitly stopped the service in the status page
        if (!sExplicitStop) {
            KeepAliveManager.scheduleRestart(this, 1500L);
        }
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        Log.d(TAG, "onTaskRemoved: app swiped from Recents, restarting service");
        if (!sExplicitStop) {
            KeepAliveManager.scheduleRestart(this, 1000L);
        }
        super.onTaskRemoved(rootIntent);
    }

    /** Called by KeepAliveReceiver on heartbeat / restart to verify the BLE link. */
    public static void requestReconnect(Context context) {
        LeService instance = sInstance;
        if (instance != null) {
            instance.scheduleReconnect(0L);
        } else {
            KeepAliveManager.startService(context);
        }
    }

    /** Explicitly stop the service from the car status page (no auto-restart). */
    public static void stopExplicitly(Context context) {
        sExplicitStop = true;
        KeepAliveManager.cancelAll(context);
        KeepAliveManager.releaseWakeLock();
        try {
            context.stopService(new Intent(context, LeService.class));
        } catch (Exception ignored) {
        }
    }

    private final BroadcastReceiver mBluetoothStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(action)) {
                int state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR);
                Log.d(TAG, "Bluetooth state changed: " + state);
                if (state == BluetoothAdapter.STATE_ON) {
                    mReconnectAttempt = 0;
                    scheduleReconnect(1500L);
                }
            } else if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(action)) {
                // iPhone just paired/connected over BR/EDR -> ANCS LE link can now come up
                if (isForceAudioDevice(LeService.this)) {
                    String audioAddr = findConnectedAudioDeviceAddress();
                    if (audioAddr != null && !audioAddr.equalsIgnoreCase(mLastGattDeviceAddress)) {
                        Log.d(TAG, "Force-audio mode: audio device changed to " + audioAddr + ", reconnecting ANCS");
                        mHandler.removeCallbacks(mReconnectRunnable);
                        if (mConnectedGatt != null) {
                            try { mConnectedGatt.close(); } catch (Exception ignored) { }
                            mConnectedGatt = null;
                        }
                        isAncsReady = false;
                        mConnecting = false;
                        if (mBluetoothAdapter != null) {
                            connectGattLe(mBluetoothAdapter.getRemoteDevice(audioAddr));
                        }
                        return;
                    }
                }
                scheduleReconnect(2000L);
            }
        }
    };

    private void registerBluetoothStateReceiver() {
        if (mReceiverRegistered) return;
        try {
            IntentFilter f = new IntentFilter();
            f.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
            f.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
            registerReceiver(mBluetoothStateReceiver, f);
            mReceiverRegistered = true;
        } catch (Exception e) {
            Log.w(TAG, "Cannot register Bluetooth state receiver: " + e.getMessage());
        }
    }

    private void unregisterBluetoothStateReceiver() {
        if (!mReceiverRegistered) return;
        try {
            unregisterReceiver(mBluetoothStateReceiver);
        } catch (Exception ignored) {
        }
        mReceiverRegistered = false;
    }

    /**
     * Attempt to reconnect to the last paired iPhone with exponential backoff.
     * Unlike a one-shot connect in onStartCommand, this survives transient
     * Android 9 / car ROM GATT errors (status 133, BLE off at boot, etc.).
     */
    private void scheduleReconnect(final long delayMs) {
        mHandler.removeCallbacks(mReconnectRunnable);
        mHandler.postDelayed(mReconnectRunnable, Math.max(0L, delayMs));
    }

    private final Runnable mReconnectRunnable = new Runnable() {
        @Override
        public void run() {
            if (isAncsReady || mConnectedGatt != null || mConnecting) return;
            try {
                if (mBluetoothAdapter == null) {
                    mBluetoothManager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
                    mBluetoothAdapter = mBluetoothManager != null ? mBluetoothManager.getAdapter() : null;
                }
                if (mBluetoothAdapter == null || !mBluetoothAdapter.isEnabled()) {
                    Log.d(TAG, "Bluetooth off, waiting for STATE_ON (backoff step " + mReconnectAttempt + ")");
                    scheduleReconnect(nextBackoff());
                    return;
                }
                SharedPreferences prefs = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE);
                String lastDevice = prefs.getString(Constants.PREF_LAST_DEVICE_ADDRESS, null);
                if (lastDevice == null || lastDevice.isEmpty()) {
                    Log.d(TAG, "No last device saved yet, retry in " + nextBackoff() + "ms");
                    scheduleReconnect(nextBackoff());
                    return;
                }
                Log.d(TAG, "Reconnect attempt " + (mReconnectAttempt + 1) + " to " + lastDevice);
                String audioAddress = findConnectedAudioDeviceAddress();
                String targetAddress = lastDevice;
                mFallbackAncsAddress = null;
                boolean forceAudio = isForceAudioDevice(LeService.this);
                if (forceAudio) {
                    if (audioAddress == null) {
                        Log.d(TAG, "Force-audio mode: no A2DP/HEADSET device connected, waiting");
                        scheduleReconnect(nextBackoff());
                        return;
                    }
                    targetAddress = audioAddress;
                } else if (audioAddress != null && !audioAddress.equalsIgnoreCase(lastDevice)) {
                    targetAddress = audioAddress;
                    mFallbackAncsAddress = lastDevice;
                }
                Log.d(TAG, "ANCS target: " + targetAddress
                        + (mFallbackAncsAddress != null ? " (fallback " + mFallbackAncsAddress + ")" : ""));
                BluetoothDevice device = mBluetoothAdapter.getRemoteDevice(targetAddress);
                if (device != null) {
                    connectGattLe(device);
                }
                scheduleReconnect(nextBackoff());
            } catch (Exception e) {
                Log.e(TAG, "Reconnect failed: " + e.getMessage());
                scheduleReconnect(nextBackoff());
            }
        }
    };

    private long nextBackoff() {
        long delay = RECONNECT_DELAYS[Math.min(mReconnectAttempt, RECONNECT_DELAYS.length - 1)];
        mReconnectAttempt++;
        return delay;
    }

    /** Return the MAC of the phone currently streaming audio / HFP to this head unit. */
    private String findConnectedAudioDeviceAddress() {
        try {
            BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
            if (bm == null) return null;
            int[] profiles = {BluetoothProfile.A2DP, BluetoothProfile.HEADSET};
            for (int profile : profiles) {
                List<BluetoothDevice> list = bm.getConnectedDevices(profile);
                if (list != null && !list.isEmpty() && list.get(0) != null) {
                    String addr = list.get(0).getAddress();
                    if (addr != null && !addr.isEmpty()) return addr;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "findConnectedAudioDeviceAddress failed: " + e.getMessage());
        }
        return null;
    }

    private Notification buildForegroundNotification() {
        String title;
        String text;
        if (isAncsReady) {
            title = "NotiBridge · 已连接 iPhone";
            text = "ANCS 通知监听中，点此查看状态与设置";
        } else {
            title = "NotiBridge · 后台保活中";
            text = "等待 iPhone 连接，点此检查权限与状态";
        }
        PendingIntent pi = PendingIntent.getActivity(
                this, 3000, new Intent(this, CarStatusActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT
                        | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0));
        return new NotificationCompat.Builder(this, Constants.NOTIFICATION_CHANNEL_ID)
                .setContentTitle(title)
                .setContentText(text)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentIntent(pi)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOngoing(true)
                .build();
    }

    private void updateForegroundNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(Constants.NOTIFICATION_ID, buildForegroundNotification());
        } catch (Exception ignored) {
        }
    }

    /**
     * ANCS requires a BLE (LE) transport connection. Dual-mode phones such as
     * iPhones are also connected over BR/EDR (A2DP/HFP); the 3-arg connectGatt
     * overload can attach to the BR/EDR link and fail with status 133.
     */
    private void connectGattLe(BluetoothDevice device) {
        if (device == null) return;
        mIphoneDevice = device;
        mLastGattDeviceAddress = device.getAddress();
        mConnecting = true;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                device.connectGatt(getApplicationContext(), false, mGattCallback,
                        BluetoothDevice.TRANSPORT_LE);
            } else {
                device.connectGatt(getApplicationContext(), false, mGattCallback);
            }
        } catch (Exception e) {
            mConnecting = false;
            Log.e(TAG, "connectGattLe failed: " + e.getMessage());
        }
    }

    private static String describeGattStatus(int status) {
        switch (status) {
            case 0: return "正常";
            case 8: return "8: 连接超时";
            case 19: return "19: 对端终止连接";
            case 22: return "22: 本地终止连接";
            case 133: return "133: GATT 连接失败/被占用（检查 iPhone 是否已开启「共享系统通知」及车机其他 BLE 服务占用）";
            default: return status + ": 未知 GATT 错误";
        }
    }

    /**
     * 继承Binder类，实现localbinder,为activity提供操作接口
     */
    public class LocalBinder extends Binder {

        public void setOnDeviceScannedListener(OnDeviceScannedListener listener) {
            mDeviceScannedListener = listener;
            Log.d(TAG, "Device scanned listener set");
        }

        public boolean isConnected() {
            return isAncsReady;
        }

        public int getLastGattStatus() {
            return mLastGattStatus;
        }

        public String getLastGattDeviceAddress() {
            return mLastGattDeviceAddress;
        }

        public String getLastGattStatusHint() {
            return describeGattStatus(mLastGattStatus);
        }

        public void startLeScan() {
            Log.d(TAG, "startLeScan");

            if (mBluetoothAdapter.getState() == BluetoothAdapter.STATE_OFF) {
                mBluetoothAdapter.enable();
            } else {
                if (mConnectedGatt != null) {
                    Log.d(TAG, "连接存在");
                } else {
                    //清空之前的扫描设备列表
                    mScannedDevices.clear();
                    //获取leScanner
                    //api above 21
                    mBluetoothLeScanner = mBluetoothAdapter.getBluetoothLeScanner();
                    // Use LOW_LATENCY: default LOW_POWER is only ~10% duty cycle
                    // (819/8192 on this head unit) and misses iPhone adverts.
                    ScanSettings scanSettings = new ScanSettings.Builder()
                            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                            .build();
                    mBluetoothLeScanner.startScan(null, scanSettings, mScanCallback);
                    //广播扫描状态
                    mStateIntent.putExtra("state", Constants.SCANNING);
                    mLocalBroadcastManager.sendBroadcast(mStateIntent);
                }
            }
        }

        public void stopLeScan() {
            Log.d(TAG, "stopLeScan");
            if (mBluetoothLeScanner != null) {
                mBluetoothLeScanner.stopScan(mScanCallback);
            }
        }

        public void connectToDevice(String deviceAddress) {
            Log.d(TAG, "connectToDevice: " + deviceAddress);
            if (mBluetoothLeScanner != null) {
                mBluetoothLeScanner.stopScan(mScanCallback);
            }

            // Car head units are dual-mode (BR/EDR for music + BLE for ANCS).
            // If the user selected a BLE address that differs from the currently
            // connected A2DP/HFP device, iOS sees TWO "UNI-Z" entries and its
            // audio route can go silent whenever ANCS is connected. Prefer the
            // audio device's address for TRANSPORT_LE so ANCS and music share
            // one identity on the iPhone; keep the original address as fallback.
            String audioAddress = findConnectedAudioDeviceAddress();
            String primaryAddress = deviceAddress;
            mFallbackAncsAddress = null;
            boolean forceAudio = isForceAudioDevice(LeService.this);
            if (forceAudio) {
                if (audioAddress == null) {
                    Log.w(TAG, "Force-audio mode: no audio device connected, refusing to connect ANCS");
                    mStateIntent.putExtra("state", Constants.DISCONNECTED);
                    mLocalBroadcastManager.sendBroadcast(mStateIntent);
                    return;
                }
                primaryAddress = audioAddress;
                Log.d(TAG, "Force-audio mode: ANCS locked to audio device " + audioAddress);
            } else if (audioAddress != null && !audioAddress.equalsIgnoreCase(deviceAddress)) {
                primaryAddress = audioAddress;
                mFallbackAncsAddress = deviceAddress;
                Log.d(TAG, "Using audio device address for ANCS: " + audioAddress
                        + " (fallback " + deviceAddress + ")");
            }

            BluetoothDevice device = mBluetoothAdapter.getRemoteDevice(primaryAddress);
            if (device != null) {
                //已经绑定，该设备在绑定的设备名单里面
                if (mBluetoothAdapter.getBondedDevices().contains(device)) {
                    connectGattLe(device);
                } else {//未绑定的设备
                    mIphoneDevice = device;
                    mLastGattDeviceAddress = primaryAddress;
                    device.createBond();
                }
            }
        }

        @TargetApi(Build.VERSION_CODES.LOLLIPOP)
        public void connectToGattServer() {
            if (mIphoneDevice != null) {
                Log.d(TAG, "connect gatt");
                connectGattLe(mIphoneDevice);
            }
        }

        public void negativeResponseToNotification(byte[] nid) {

            byte[] action = {
                    (byte) 0x02,
                    //UID
                    nid[0], nid[1], nid[2], nid[3],
                    //action id
                    (byte) 0x01,

            };

            //如果已经绑定，而且此时未断开
            if (mConnectedGatt != null) {
                BluetoothGattService service = mConnectedGatt.getService(UUID.fromString(Constants.service_ancs));
                if (service == null) {
                    Log.d(TAG, "cant find service");
                } else {
                    Log.d(TAG, "find service");
                    BluetoothGattCharacteristic characteristic = service.getCharacteristic(UUID.fromString(Constants.characteristics_control_point));
                    if (characteristic == null) {
                        Log.d(TAG, "cant find chara");
                    } else {
                        Log.d(TAG, "find chara");
                        characteristic.setValue(action);
                        mConnectedGatt.writeCharacteristic(characteristic);
                    }
                }
            }
        }

        public void positiveResponseToNotification(byte[] nid) {

            byte[] action = {
                    (byte) 0x02,
                    //UID
                    nid[0], nid[1], nid[2], nid[3],
                    //action id
                    (byte) 0x00,

            };

            //如果已经绑定，而且此时未断开
            if (mConnectedGatt != null) {
                BluetoothGattService service = mConnectedGatt.getService(UUID.fromString(Constants.service_ancs));
                if (service == null) {
                    Log.d(TAG, "cant find service");
                } else {
                    Log.d(TAG, "find service");
                    BluetoothGattCharacteristic characteristic = service.getCharacteristic(UUID.fromString(Constants.characteristics_control_point));
                    if (characteristic == null) {
                        Log.d(TAG, "cant find chara");
                    } else {
                        Log.d(TAG, "find chara");
                        characteristic.setValue(action);
                        mConnectedGatt.writeCharacteristic(characteristic);
                    }
                }
            }
        }

        public void retrieveMoreInfo(byte[] nid) {

            byte[] getNotificationAttribute = {
                    (byte) 0x00,
                    //UID
                    nid[0], nid[1], nid[2], nid[3],

                    //title
                    (byte) 0x01, (byte) 0xff, (byte) 0xff,
                    //message
                    (byte) 0x03, (byte) 0xff, (byte) 0xff
            };


            //如果已经绑定，而且此时未断开
            if (mConnectedGatt != null) {
                BluetoothGattService service = mConnectedGatt.getService(UUID.fromString(Constants.service_ancs));
                if (service == null) {
                    Log.d(TAG, "cant find service");
                } else {
                    Log.d(TAG, "find service");
                    BluetoothGattCharacteristic characteristic = service.getCharacteristic(UUID.fromString(Constants.characteristics_control_point));
                    if (characteristic == null) {
                        Log.d(TAG, "cant find chara");
                    } else {
                        Log.d(TAG, "find chara");
                        characteristic.setValue(getNotificationAttribute);
                        mConnectedGatt.writeCharacteristic(characteristic);
                    }
                }
            }
        }
    }


    private class LocalScanCallBack extends ScanCallback {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            BluetoothDevice device = result.getDevice();
            String deviceName = device.getName();
            // Fallback: read the local name straight from the advertisement.
            // Most BLE peripherals (including iOS) do NOT include a name in
            // their adv packet, so also detect ANCS by service UUID.
            boolean hasAncsUuid = false;
            if (result.getScanRecord() != null) {
                if (deviceName == null || deviceName.isEmpty()) {
                    deviceName = result.getScanRecord().getDeviceName();
                }
                hasAncsUuid = result.getScanRecord().getServiceUuids() != null
                        && result.getScanRecord().getServiceUuids().contains(new ParcelUuid(UUID.fromString(Constants.service_ancs)));
            }
            String deviceAddress = device.getAddress();
            String tail = deviceAddress != null && deviceAddress.length() >= 4
                    ? deviceAddress.substring(deviceAddress.length() - 5) : "";
            String finalDeviceName;
            if (deviceName != null && !deviceName.isEmpty()) {
                finalDeviceName = deviceName;
            } else if (hasAncsUuid) {
                finalDeviceName = "iPhone (ANCS) · " + tail;
            } else {
                finalDeviceName = "BLE 设备 · " + tail;
            }

            Log.d(TAG, "onScanResult Device: " + finalDeviceName + " Address: " + deviceAddress);

            boolean isNew = !mScannedDevices.contains(device);
            if (isNew) {
                mScannedDevices.add(device);
            }

            // Notify on first sight, and again when a name arrives for a
            // device that was previously reported as "Unknown Device".
            String previous = mDeviceNames.get(deviceAddress);
            boolean nameImproved = "Unknown Device".equals(previous)
                    && !"Unknown Device".equals(finalDeviceName);
            if (isNew || nameImproved) {
                mDeviceNames.put(deviceAddress, finalDeviceName);

                // 直接回调通知MainActivity
                if (mDeviceScannedListener != null) {
                    mDeviceScannedListener.onDeviceScanned(finalDeviceName, deviceAddress);
                    Log.d(TAG, "Callback invoked for device: " + finalDeviceName + " (" + deviceAddress + ")");
                } else {
                    Log.w(TAG, "Device scanned listener is null");
                }

                //同时发送广播（保持兼容）
                Intent deviceFoundBroadcast = new Intent(Constants.ACTION_DEVICE_FOUND);
                deviceFoundBroadcast.putExtra("device_name", finalDeviceName);
                deviceFoundBroadcast.putExtra("device_address", deviceAddress);
                mLocalBroadcastManager.sendBroadcast(deviceFoundBroadcast);
            }
        }
    }

    /**
     * 连接gatt server结果处理回调类
     */
    private class LocalBluetoothGattCallback extends BluetoothGattCallback {

        @Override
        public void onConnectionStateChange(BluetoothGatt gatt, int status, int newState) {
            mLastGattStatus = status;
            mConnecting = false;
            if (gatt != null && gatt.getDevice() != null) {
                mLastGattDeviceAddress = gatt.getDevice().getAddress();
            }
            Log.d(TAG, "onConnectionStateChange status=" + status + " newState=" + newState
                    + " (" + describeGattStatus(status) + ")");
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                Log.d(TAG, "connected");
                mReconnectAttempt = 0;
                mFallbackAncsAddress = null;
                mHandler.removeCallbacks(mReconnectRunnable);

                // mStateIntent.putExtra("state", Constants.CONNECT_SUCCESS);
                // sendBroadcast(mStateIntent);

                mConnectedGatt = gatt;
                gatt.discoverServices();
                updateForegroundNotification();
            }
            if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                Log.d(TAG, "disconnected");

                mConnectedGatt = null;
                isAncsReady = false;
                try {
                    gatt.close(); // Release GATT client so subsequent connects don't hit 133
                } catch (Exception ignored) {
                }
                mStateIntent.putExtra("state", Constants.DISCONNECTED);
                mLocalBroadcastManager.sendBroadcast(mStateIntent);
                getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
                        .edit().putBoolean("ancs_connected", false).apply();
                updateForegroundNotification();

                // Auto-reconnect with exponential backoff (background keep-alive)
                scheduleReconnect(3000L);

                // If we tried the audio device's address first and it failed,
                // retry once on the originally selected BLE address.
                String fallback = mFallbackAncsAddress;
                if (!isForceAudioDevice(LeService.this)
                        && status != BluetoothGatt.GATT_SUCCESS && fallback != null) {
                    mFallbackAncsAddress = null;
                    Log.d(TAG, "ANCS on audio address failed (status=" + status
                            + "), falling back to " + fallback);
                    try {
                        if (mBluetoothAdapter != null) {
                            connectGattLe(mBluetoothAdapter.getRemoteDevice(fallback));
                        }
                    } catch (Exception ignored) {
                    }
                }
            }
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt gatt, int status) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                BluetoothGattService ancsService = gatt.getService(UUID.fromString(Constants.service_ancs));
                if (ancsService == null) {
                    Log.d(TAG, "ANCS cannot find");
                } else {
                    Log.d(TAG, "ANCS find");

                    // 找到 ANCS 服务，说明连接成功，发送广播更新 UI
                    // mStateIntent.putExtra("state", Constants.CONNECT_SUCCESS);
                    // sendBroadcast(mStateIntent);
                    // Log.d(TAG, "Sent CONNECT_SUCCESS broadcast");

                    mANCSService = ancsService;
                    mDataSourceChar = ancsService.getCharacteristic(UUID.fromString(Constants.characteristics_data_source));
                    mPointControlChar = ancsService.getCharacteristic(UUID.fromString(Constants.characteristics_control_point));
                    mNotificationSourceChar = ancsService.getCharacteristic(UUID.fromString(Constants.characteristics_notification_source));

                    setNotificationEnabled(mDataSourceChar);
                }
            }
        }

        @Override
        public void onDescriptorWrite(BluetoothGatt gatt, BluetoothGattDescriptor descriptor, int status) {
            Log.d(TAG, " onDescriptorWrite:: " + status);

            // Notification source
            if (status == BluetoothGatt.GATT_SUCCESS) {
                if (descriptor.getCharacteristic().getUuid().equals(UUID.fromString(Constants.characteristics_data_source))) {
                    setNotificationEnabled(mNotificationSourceChar);
                    Log.d(TAG, "data_source 订阅成功 ");
                }
                if (descriptor.getCharacteristic().getUuid().equals(UUID.fromString(Constants.characteristics_notification_source))) {
                    Log.d(TAG, "notification_source　订阅成功 ");

                    // ANCS 完全就绪，发送连接成功广播更新 UI
                    isAncsReady = true;
                    mStateIntent.putExtra("state", Constants.CONNECT_SUCCESS);
                    mLocalBroadcastManager.sendBroadcast(mStateIntent);
                    getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
                            .edit().putBoolean("ancs_connected", true).apply();
                    Log.d(TAG, "ANCS ready, sent CONNECT_SUCCESS broadcast");
                    mReconnectAttempt = 0;
                    mHandler.removeCallbacks(mReconnectRunnable);
                    updateForegroundNotification();

                    // Read the device name (0x2A00) after connecting - this may
                    // contain a Chinese name that was absent from the adv packet.
                    try {
                        BluetoothGattService gattService =
                                mConnectedGatt.getService(UUID.fromString("00001800-0000-1000-8000-00805f9b34fb"));
                        if (gattService != null) {
                            BluetoothGattCharacteristic nameChar = gattService.getCharacteristic(
                                    UUID.fromString("00002a00-0000-1000-8000-00805f9b34fb"));
                            if (nameChar != null) mConnectedGatt.readCharacteristic(nameChar);
                        }
                    } catch (Exception ignored) {
                    }

                    // Save last connected device address
                    if (mConnectedGatt != null && mConnectedGatt.getDevice() != null) {
                        String deviceAddress = mConnectedGatt.getDevice().getAddress();
                        SharedPreferences prefs = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE);
                        prefs.edit().putString(Constants.PREF_LAST_DEVICE_ADDRESS, deviceAddress).apply();
                        Log.d(TAG, "Saved last connected device address: " + deviceAddress);
                    }
                }
            }

        }

        @Override
        public void onCharacteristicRead(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic, int status) {
            if (status == BluetoothGatt.GATT_SUCCESS
                    && characteristic.getUuid().toString().equalsIgnoreCase("00002a00-0000-1000-8000-00805f9b34fb")) {
                byte[] val = characteristic.getValue();
                if (val != null && val.length > 0) {
                    String name = new String(val, java.nio.charset.StandardCharsets.UTF_8).trim();
                    Log.d(TAG, "Read remote device name: " + name);
                    if (!name.isEmpty()) {
                        Intent deviceFoundBroadcast = new Intent(Constants.ACTION_DEVICE_FOUND);
                        deviceFoundBroadcast.putExtra("device_name", name);
                        deviceFoundBroadcast.putExtra("device_address", gatt.getDevice().getAddress());
                        mLocalBroadcastManager.sendBroadcast(deviceFoundBroadcast);
                    }
                }
            }
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic, int status) {
            Log.d(TAG, "onCharacteristicWrite");
            if (Constants.characteristics_control_point.toString().equals(characteristic.getUuid().toString())) {
                Log.d(TAG, "control_point  Write successful");

            }
        }

        @Override
        public void onDescriptorRead(BluetoothGatt gatt, BluetoothGattDescriptor descriptor, int status) {
            Log.d(TAG, "onDescriptorRead");
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic) {
            if (Constants.characteristics_notification_source.toString().equals(characteristic.getUuid().toString())) {
//                Log.d(TAG, "notification_source Changed");

                byte[] nsData = characteristic.getValue();
                com.oxygenlost.notibridge.dataprocess.Notification notification = new com.oxygenlost.notibridge.dataprocess.Notification(nsData);
                int notificationId = notification.getIntegerNid(); // Get integer NID

                // Create a new DataHandler for this notification ID
                DataHandler dataHandler = new DataHandler();
                mDataHandlers.put(notificationId, dataHandler);
                if (notification.getCategory() != null) {
                    mCategories.put(notificationId, notification.getCategory());
                }
                Log.d(TAG, "New DataHandler created for NID: " + notificationId + ". Map size: " + mDataHandlers.size());

                mNotificationIntent.putExtra("notice", notification);

//                Log.d(TAG, "EventId:" + String.format("%d", nsData[0]) +
//                        " EventFlags:" + String.format("%02x", nsData[1]) +
//                        " Category id:" + String.format("%d", nsData[2]) +
//                        " Category Count:" + String.format("%d", nsData[3]) +
//                        " NotificationUId:" + String.format("%02X%02X%02X%02X", nsData[4], nsData[5], nsData[6], nsData[7]));

                if ((nsData[0] & 0x02) > 0) {
                    Log.d(TAG, "Sending broadcast for removed notification");
                    mLocalBroadcastManager.sendBroadcast(mNotificationIntent);
                    mDataHandlers.remove(notificationId); // Remove handler if notification is removed
                } else {
//                    Log.d(TAG, "Requesting more info about notification");
                    getMoreAboutNotification(nsData);
                }
            }
            if (Constants.characteristics_data_source.toString().equals(characteristic.getUuid().toString())) {
                Log.d(TAG, "characteristics_data_source changed");

                byte[] get_data = characteristic.getValue();
                Log.d(TAG, "Received data length: " + get_data.length);

                // Extract NID from data_source packet (bytes 1-4 after CommandID)
                if (get_data.length < 5) {
                    Log.e(TAG, "Data source packet too short to contain NID.");
                    return;
                }
                int notificationId = (get_data[4] & 0xFF) << 24 | (get_data[3] & 0xFF) << 16 | (get_data[2] & 0xFF) << 8 | (get_data[1] & 0xFF);

                DataHandler dataHandler = mDataHandlers.get(notificationId);

                if (dataHandler == null) {
                    Log.w(TAG, "No DataHandler found for NID: " + notificationId + ". Skipping data processing.");
                    return;
                }

                // 打印原始数据（hex格式）
                StringBuilder hexString = new StringBuilder();
                for (byte b : get_data) {
                    hexString.append(String.format("%02X ", b));
                }
                Log.d(TAG, "Raw data (hex): " + hexString.toString());

                // 打印可读的ASCII部分
                StringBuilder asciiString = new StringBuilder();
                for (byte b : get_data) {
                    if (b >= 32 && b < 127) {
                        asciiString.append((char)b);
                    } else {
                        asciiString.append(".");
                    }
                }
                Log.d(TAG, "ASCII representation: " + asciiString.toString());

                if (!dataHandler.isStarted()) {
                    Log.d(TAG, "DataHandler init for NID: " + notificationId);
                    dataHandler.init(get_data, notificationId); // Pass notificationId
                } else {
                    Log.d(TAG, "DataHandler append data for NID: " + notificationId);
                    dataHandler.appendData(get_data);
                }

                Log.d(TAG, "DataHandler isFinished for NID " + notificationId + ": " + dataHandler.isFinished());

                if (dataHandler.isFinished()) {
                    dataHandler.parseData();
                    String title = dataHandler.getAttributeTitle();
                    String message = dataHandler.getAttributeMessage();
                    Log.d(TAG, "**Parsed title for NID " + notificationId + ": " + title);
                    Log.d(TAG, "**Parsed message for NID " + notificationId + ": " + message);

                    com.oxygenlost.notibridge.dataprocess.Notification notification = new com.oxygenlost.notibridge.dataprocess.Notification(dataHandler.getNotificationId()); // Re-create notification object with original NID
                    notification.setTitle(title);
                    notification.setMessage(message);
                    mDataIntent.putExtra("content", notification);
                    Log.d(TAG, "Sending ACTION_DATA_SOURCE broadcast for NID: " + notificationId);
                    mLocalBroadcastManager.sendBroadcast(mDataIntent);

                    // Send HTTP request
                    sendNotificationHttpRequest(title, message);

                    // Show floating overlay on the instrument cluster
                    String category = mCategories.remove(notificationId);
                    OverlayService.showFromNotifier(LeService.this, title, message, category);

                    mDataHandlers.remove(notificationId); // Remove handler after processing
                    Log.d(TAG, "DataHandler for NID " + notificationId + " removed. Map size: " + mDataHandlers.size());
                }
            }

            if (Constants.characteristics_control_point.toString().equals(characteristic.getUuid().toString())) {
                Log.d(TAG, "characteristics_control_point changed");
                byte[] cpData = characteristic.getValue();
            }
        }
    }

    /** Request exemption from battery optimization (called from the car status page). */
    public static void requestBatteryOptimizationExemption(Context context) {
        try {
            android.os.PowerManager pm = (android.os.PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (pm != null && pm.isIgnoringBatteryOptimizations(context.getPackageName())) {
                Log.d(TAG, "Already exempt from battery optimization");
                return;
            }
            Intent intent = new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    android.net.Uri.parse("package:" + context.getPackageName()));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            Log.d(TAG, "Requested battery optimization exemption");
        } catch (Exception e) {
            Log.w(TAG, "Cannot request battery exemption: " + e.getMessage());
        }
    }

    private void setNotificationEnabled(BluetoothGattCharacteristic characteristic) {
        mConnectedGatt.setCharacteristicNotification(characteristic, true);
        BluetoothGattDescriptor descriptor = characteristic.getDescriptor(UUID.fromString(Constants.descriptor_config));
        if (descriptor != null) {
            descriptor.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
            mConnectedGatt.writeDescriptor(descriptor);
        }
    }

    private void getMoreAboutNotification(byte[] nsData) {
        byte[] getNotificationAttribute = {
                (byte) 0x00,
                //UID
                nsData[4], nsData[5], nsData[6], nsData[7],
                //app id
                //(byte) 0x00,
                //title
                (byte) 0x01, (byte) 0xff, (byte) 0xff,
                //message
                (byte) 0x03, (byte) 0xff, (byte) 0xff
        };

        if (mConnectedGatt != null) {
            mPointControlChar.setValue(getNotificationAttribute);
            mConnectedGatt.writeCharacteristic(mPointControlChar);
        }
    }

    private void sendNotificationHttpRequest(String title, String message) {
        SharedPreferences prefs = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE);
        String apiKey = prefs.getString(Constants.PREF_API_KEY, "");

        if (apiKey.isEmpty()) {
            Log.w(TAG, "API Key is not set. Skipping HTTP notification.");
            return;
        }

        new Thread(() -> {
            HttpURLConnection urlConnection = null;
            try {
                String encodedTitle = URLEncoder.encode(title, "UTF-8");
                String encodedMessage = URLEncoder.encode(message, "UTF-8");
                String urlString = Constants.NOTIFY_BASE_URL + apiKey + "/" + encodedTitle + "/" + encodedMessage;
                URL url = new URL(urlString);

                urlConnection = (HttpURLConnection) url.openConnection();
                urlConnection.setRequestMethod("GET");
                urlConnection.setConnectTimeout(5000); // 5 seconds
                urlConnection.setReadTimeout(5000);    // 5 seconds

                int responseCode = urlConnection.getResponseCode();
                if (responseCode == HttpURLConnection.HTTP_OK) {
                    BufferedReader in = new BufferedReader(new InputStreamReader(urlConnection.getInputStream()));
                    String inputLine;
                    StringBuilder response = new StringBuilder();
                    while ((inputLine = in.readLine()) != null) {
                        response.append(inputLine);
                    }
                    in.close();
                    Log.d(TAG, "HTTP Notification Success: " + response.toString());
                } else {
                    Log.e(TAG, "HTTP Notification Failed: Response Code " + responseCode);
                }

            } catch (Exception e) {
                Log.e(TAG, "HTTP Notification Error: " + e.getMessage());
            } finally {
                if (urlConnection != null) {
                    urlConnection.disconnect();
                }
            }
        }).start();
    }
}

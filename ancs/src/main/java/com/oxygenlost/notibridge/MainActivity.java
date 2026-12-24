package com.oxygenlost.notibridge;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.cardview.widget.CardView;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import android.content.SharedPreferences;
import androidx.core.content.ContextCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.oxygenlost.notibridge.dataprocess.Notification;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

public class MainActivity extends Activity {

    //log TAG
    private static final String TAG = Constants.AUTHOR + "MainActivity";
    private static final int PERMISSION_REQUEST_CODE = 1;

    HashMap<Integer, byte[]> mDataMap = new HashMap<>();

    private List<Notification> list = new ArrayList<Notification>();
    private List<ScannedDevice> scannedDeviceList = new ArrayList<ScannedDevice>();
    private DeviceListAdapter deviceListAdapter;
    private AlertDialog deviceSelectionDialog;

    //ui view
    private Button mConnectGattBtn;
    private Button mBtDevicesBtn; // Connected / bonded Bluetooth device reader
    private Button mSettingsBtn; // Overlay settings button
    private Button mCarStatusBtn; // Car status & keep-alive self-check
    private TextView mShowTitleTextView;
    private FrameLayout mContentLayout;
    private TextView mShowStateIV;
    private RecyclerView mRecyclerView;
    private LocalAdapter localAdapter;
    //MyOnClickListener
    private MyOnClickListener myOnClickListener = new MyOnClickListener();

    byte[] nid;

    //service connection
    LeService.LocalBinder mService;
    ServiceConnection conn = new ServiceConnection() {

        @Override
        public void onServiceConnected(ComponentName componentName, IBinder iBinder) {
            Log.d(TAG, "onServiceConnected");
            mService = (LeService.LocalBinder) iBinder;

            // 设置设备扫描监听器
            mService.setOnDeviceScannedListener(new LeService.OnDeviceScannedListener() {
                @Override
                public void onDeviceScanned(String deviceName, String deviceAddress) {
                    Log.d(TAG, "onDeviceScanned callback: " + deviceName + " (" + deviceAddress + ")");

                    // 在主线程更新UI
                    runOnUiThread(() -> {
                        ScannedDevice device = new ScannedDevice(deviceName, deviceAddress);
                        upsertScannedDevice(device);
                    });
                }
            });

            // 检查是否已经连接（处理 Service 创建前就已连接的情况）
            if (mService.isConnected()) {
                Log.d(TAG, "Already connected, updating UI");
                mConnectGattBtn.setVisibility(View.GONE);
                    mShowStateIV.setText("●");
                    mShowStateIV.setTextColor(0xFFB0BEC5);
                mShowTitleTextView.setText("Connected Device"); // Use the correct string
            } else {
                // If not connected, try to auto-connect to the last device
                SharedPreferences prefs = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE);
                String lastDeviceAddress = prefs.getString(Constants.PREF_LAST_DEVICE_ADDRESS, null);

                if (lastDeviceAddress != null && !lastDeviceAddress.isEmpty()) {
                    Log.d(TAG, "Attempting to auto-connect to last device: " + lastDeviceAddress);
                    showMessage("Attempting to auto-connect to last device...");
                    mService.connectToDevice(lastDeviceAddress);
                } else {
                    Log.d(TAG, "No last connected device found for auto-connect.");
                    // Ensure UI reflects real system Bluetooth state
                    mConnectGattBtn.setVisibility(View.VISIBLE);
                mShowStateIV.setText("●");
                mShowStateIV.setTextColor(0xFFB0BEC5);
                    updateConnectionStatus();
                }
            }
        }
        @Override
        public void onServiceDisconnected(ComponentName componentName) { }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.layout_main);
        initView();
        //开启蓝牙连接的服务
        Intent serviceIntent = new Intent(MainActivity.this, LeService.class);
        // For Android O and above, use startForegroundService
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ContextCompat.startForegroundService(MainActivity.this, serviceIntent);
        } else {
            startService(serviceIntent);
        }
        bindService(serviceIntent, conn, Context.BIND_AUTO_CREATE);

        // 请求蓝牙权限 (Android 12+)
        requestBluetoothPermissions();

        // Request POST_NOTIFICATIONS permission for Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, PERMISSION_REQUEST_CODE);
            }
        }
    }

    private void requestBluetoothPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Android 12+ 需要新的蓝牙权限
            String[] permissions = new String[]{
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.ACCESS_FINE_LOCATION
            };

            boolean needRequest = false;
            for (String permission : permissions) {
                if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                    needRequest = true;
                    break;
                }
            }

            if (needRequest) {
                requestPermissions(permissions, PERMISSION_REQUEST_CODE);
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            // Android 6-11 需要位置权限进行蓝牙扫描
            String[] permissions = new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION
            };

            boolean needRequest = false;
            for (String permission : permissions) {
                if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                    needRequest = true;
                    break;
                }
            }

            if (needRequest) {
                requestPermissions(permissions, PERMISSION_REQUEST_CODE);
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_CODE) {
            boolean allGranted = true;
            for (int result : grantResults) {
                if (result != PackageManager.PERMISSION_GRANTED) {
                    allGranted = false;
                    break;
                }
            }

            if (allGranted) {
                showMessage("蓝牙权限已授予");
            } else {
                showMessage("需要蓝牙权限才能使用此应用");
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        LocalBroadcastManager.getInstance(this).unregisterReceiver(mGattUpdateReceiver);
        try {
            unregisterReceiver(mBluetoothStateReceiver);
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        Log.d(TAG, "onResume called");
        // Android 13+ (API 33+) requires specifying RECEIVER_NOT_EXPORTED
        // LocalBroadcastManager does not require RECEIVER_NOT_EXPORTED
        LocalBroadcastManager.getInstance(this).registerReceiver(mGattUpdateReceiver, makeGattUpdateIntentFilter());
        Log.d(TAG, "LocalBroadcastManager Receiver registered");
        try {
            IntentFilter btFilter = new IntentFilter();
            btFilter.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
            btFilter.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
            btFilter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
            registerReceiver(mBluetoothStateReceiver, btFilter);
        } catch (Exception ignored) {
        }

        // 检查是否已经连接（可能在 Activity 启动前就连接了）
        if (mService != null) {
            // 可以在这里检查连接状态或更新 UI
            Log.d(TAG, "Service is bound, checking connection status");
        }
        updateConnectionStatus();
    }

    private final BroadcastReceiver mBluetoothStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(action)
                    || BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action)
                    || BluetoothAdapter.ACTION_STATE_CHANGED.equals(action)) {
                updateConnectionStatus();
            }
        }
    };

    /**
     * Show the real system Bluetooth connection state instead of a misleading
     * "No Device" when classic profiles (A2DP/HFP) are connected but ANCS is
     * not yet subscribed.
     */
    private void updateConnectionStatus() {
        if (mShowTitleTextView == null || mConnectGattBtn == null) return;
        if (mService != null && mService.isConnected()) {
            mShowTitleTextView.setText("已连接 iPhone · ANCS 通知监听中");
            mConnectGattBtn.setText("重新扫描");
            if (mShowStateIV != null) {
                mShowStateIV.setText("●");
                mShowStateIV.setTextColor(0xFF66BB6A);
            }
            return;
        }
        int connected = countSystemConnectedBluetoothDevices();
        if (connected > 0) {
            mShowTitleTextView.setText("蓝牙已连 " + connected + " 台 · 等待 ANCS");
        } else {
            mShowTitleTextView.setText("等待连接 iPhone（后台保活中）");
        }
        mConnectGattBtn.setText("扫描连接");
        if (mShowStateIV != null) {
            mShowStateIV.setText("●");
            mShowStateIV.setTextColor(0xFFFFA726);
        }
    }

    private int countSystemConnectedBluetoothDevices() {
        try {
            BluetoothManager manager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
            if (manager == null) return 0;
            java.util.Set<String> addresses = new java.util.HashSet<>();
            for (int p : BtProfiles.ALL) {
                try {
                    List<BluetoothDevice> list = manager.getConnectedDevices(p);
                    if (list != null) {
                        for (BluetoothDevice d : list) {
                            if (d != null && d.getAddress() != null) addresses.add(d.getAddress());
                        }
                    }
                } catch (Exception ignored) {
                }
            }
            return addresses.size();
        } catch (Exception ignored) {
            return 0;
        }
    }

    private void showConnectedDevicesDialog() {
        String hint = mService != null ? mService.getLastGattStatusHint() : "";
        new ConnectedDevicesDialog(this, new ConnectedDevicesDialog.Callback() {
            @Override
            public void onDeviceSelected(String address, String name) {
                if (mService == null) {
                    showMessage("Service not ready");
                    return;
                }
                // Remember selection so auto-connect can use it even before ANCS is ready
                getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
                        .edit().putString(Constants.PREF_LAST_DEVICE_ADDRESS, address).apply();
                mService.connectToDevice(address);
                showMessage("Connecting to " + name);
            }
            @Override
            public void onRequestBleScan() {
                if (mConnectGattBtn != null) mConnectGattBtn.performClick();
            }
        }, hint).show();
    }

    /**
     * 初始化界面
     */
    private void initView() {
        mConnectGattBtn = (Button) findViewById(R.id.connect_gatt_btn);
        mConnectGattBtn.setOnClickListener(myOnClickListener);

        mBtDevicesBtn = (Button) findViewById(R.id.bt_devices_btn);
        mBtDevicesBtn.setOnClickListener(myOnClickListener);

        mSettingsBtn = (Button) findViewById(R.id.settings_btn); // Link settings button
        mSettingsBtn.setOnClickListener(myOnClickListener); // Add click listener
        mSettingsBtn.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                showApiKeyInputDialog();
                return true;
            }
        });

        mCarStatusBtn = (Button) findViewById(R.id.car_status_btn);
        mCarStatusBtn.setOnClickListener(myOnClickListener);

        mShowTitleTextView = (TextView) findViewById(R.id.title_text_textview);
        mContentLayout = (FrameLayout) findViewById(R.id.layout_content);
        mShowStateIV = (TextView) findViewById(R.id.show_state_iv);

        // 拿到RecyclerView
        mRecyclerView = (RecyclerView) findViewById(R.id.list);
        // 设置LinearLayoutManager
        LinearLayoutManager mLinearLayoutManager = new LinearLayoutManager(this);
        mRecyclerView.setLayoutManager(mLinearLayoutManager);
        // 设置ItemAnimator
        RecyclerView.ItemAnimator itemAnimator = new RecyclerView.ItemAnimator() {
            @Override
            public boolean animateDisappearance(@NonNull RecyclerView.ViewHolder viewHolder, @NonNull ItemHolderInfo preLayoutInfo, @Nullable ItemHolderInfo postLayoutInfo) {
                return false;
            }
            @Override
            public boolean animateAppearance(@NonNull RecyclerView.ViewHolder viewHolder, @Nullable ItemHolderInfo preLayoutInfo, @NonNull ItemHolderInfo postLayoutInfo) {
                return false;
            }
            @Override
            public boolean animatePersistence(@NonNull RecyclerView.ViewHolder viewHolder, @NonNull ItemHolderInfo preLayoutInfo, @NonNull ItemHolderInfo postLayoutInfo) {
                return false;
            }
            @Override
            public boolean animateChange(@NonNull RecyclerView.ViewHolder oldHolder, @NonNull RecyclerView.ViewHolder newHolder, @NonNull ItemHolderInfo preLayoutInfo, @NonNull ItemHolderInfo postLayoutInfo) {
                return false;
            }
            @Override
            public void runPendingAnimations() {

            }
            @Override
            public void endAnimation(RecyclerView.ViewHolder item) {
            }
            @Override
            public void endAnimations() {
            }

            @Override
            public boolean isRunning() {
                return false;
            }
        };
        mRecyclerView.setItemAnimator(new DefaultItemAnimator());
        // 设置固定大小
        mRecyclerView.setHasFixedSize(true);
        // 初始化自定义的适配器
        localAdapter = new LocalAdapter((ArrayList<Notification>) list);
        localAdapter.setOnItemClickListener(new LocalAdapter.OnRecyclerViewItemClickListener() {
            @Override
            public void onItemClick(View view, int positionNoUse, Notification no) {
                //获得被点击的按钮所在的cardview上的隐藏部分
                RelativeLayout moreLayout = (RelativeLayout) ((ViewGroup) view.getParent().getParent()).findViewById(R.id.more_info_layout);
                //获得被点击按钮所在的cardview
                CardView cardView = (CardView) moreLayout.getParent().getParent();
                int position = mRecyclerView.getChildAdapterPosition(cardView);

                //显示更多按钮被点击
                if (view.getId() == R.id.more_info_btn) {
                    if (moreLayout.getVisibility() == View.GONE) {//如果是gone状态，则改为visible
                        moreLayout.setVisibility(View.VISIBLE);
                    } else {//如果是visible状态，则改为gone
                        moreLayout.setVisibility(View.GONE);
                    }
                }
                //点击收起按钮，相应的morelayout消失
                if (view.getId() == R.id.back_btn) {
                    if (moreLayout.getVisibility() == View.VISIBLE) {
                        moreLayout.setVisibility(View.GONE);
                    }
                }
                //negative按钮被点击
                if (view.getId() == R.id.negative_btn) {
                    if (moreLayout.getVisibility() == View.VISIBLE) {
                        moreLayout.setVisibility(View.GONE);
                    }
                    mService.negativeResponseToNotification(list.get(position).getNid());
                    list.remove(position);
                    localAdapter.notifyDataSetChanged();
                }
                //positive按钮被点击
                if (view.getId() == R.id.positive_btn) {
                    mService.positiveResponseToNotification(list.get(position).getNid());
                }
            }
        });
        // 为mRecyclerView设置适配器
        mRecyclerView.setAdapter(localAdapter);
    }


    /**
     * 更新界面
     */
    private void updateUI(Notification notification) {
        Log.d(TAG, "updateUI called, eventId=" + notification.getEventId() + ", title=" + notification.getTitle() + ", message=" + notification.getMessage());
        Log.d(TAG, "Current notification list size: " + list.size());

        //新增消息
        if (notification.getEventId() == 0) {
                list.add(0, notification); // Add at the beginning
                Log.d(TAG, "Added new notification. List size now: " + list.size());
                localAdapter.notifyDataSetChanged();
                Log.d(TAG, "Adapter notified for new notification");
        }
        //消息更改
        if (notification.getEventId() == 1) {
            Log.d(TAG, "Notification modified event");
            for (Notification notification1 : list) {
                if (notification.getIntegerNid() == notification1.getIntegerNid()) {
                    list.remove(list.indexOf(notification1));
                    list.add(list.indexOf(notification1),notification);
                }
            }
            localAdapter.notifyDataSetChanged();
        }
        //消息删除
        if (notification.getEventId() == 2) {
            Log.d(TAG, "Notification removed event");
            for (Notification notification1 : list) {
                if (notification.getIntegerNid() == notification1.getIntegerNid()) {
                    list.remove(list.indexOf(notification1));
                }
            }
            localAdapter.notifyDataSetChanged();
        }

    }


    private final BroadcastReceiver mGattUpdateReceiver = new BroadcastReceiver() {

        @Override
        public void onReceive(Context context, Intent intent) {
            final String action = intent.getAction();
            Log.d(TAG, "BroadcastReceiver received action: " + action); // Diagnostic log

            if (Constants.ACTION_NOTIFICATION_SOURCE.equals(action)) {
                Log.d(TAG, "ACTION_NOTIFICATION_SOURCE received");
                Notification notification = (Notification) intent.getSerializableExtra("notice");
                if (notification != null) {
                    Log.d(TAG, "Notification object received from notification source");
                    updateUI(notification);
                } else {
                    Log.e(TAG, "Notification object is null!");
                }
            }
            if (Constants.ACTION_DATA_SOURCE.equals(action)) {
                Log.d(TAG, "ACTION_DATA_SOURCE received");
                Notification notification = (Notification) intent.getSerializableExtra("content");
                if (notification != null) {
                    Log.d(TAG, "Notification object received from data source");
                    updateUI(notification);
                } else {
                    Log.e(TAG, "Notification content is null!");
                }
            }
            if (Constants.ACTION_DEVICE_FOUND.equals(action)) {
                String deviceName = intent.getStringExtra("device_name");
                String deviceAddress = intent.getStringExtra("device_address");

                Log.d(TAG, "ACTION_DEVICE_FOUND received: " + deviceName + " (" + deviceAddress + ")");
                Log.d(TAG, "scannedDeviceList size before: " + scannedDeviceList.size());
                Log.d(TAG, "deviceListAdapter is null: " + (deviceListAdapter == null));

                ScannedDevice device = new ScannedDevice(deviceName, deviceAddress);
                upsertScannedDevice(device);
            }
            if (Constants.ACTION_STATE_INFO.equals(action)) {
                String state = intent.getStringExtra("state");
                Log.d(TAG, "Received ACTION_STATE_INFO with state: " + state);

                if (state == null) return;

                switch (state) {
                    case Constants.BOND_FAIL:
                        // Handle bond failure
                        break;
                    case Constants.DEVICE_FIND:
                        showMessage(Constants.DEVICE_FIND);
                        break;
                    case Constants.SCANNING:
                        showMessage("Scanning for devices...");
                        break;
                    case Constants.NO_BLUETOOTH:
                        showMessage("enable bluetooth");
                        break;
                    case Constants.DISCONNECTED:
                        mConnectGattBtn.setVisibility(View.VISIBLE);
                        mConnectGattBtn.setClickable(true);
                        updateConnectionStatus();
                        list.clear();
                        if (localAdapter != null) {
                            localAdapter.notifyDataSetChanged();
                        }
                        break;
                    case Constants.CONNECT_SUCCESS:
                        Log.d(TAG, "CONNECT_SUCCESS received, updating UI");
                        showMessage(Constants.CONNECT_SUCCESS);
                        mConnectGattBtn.setVisibility(View.GONE);
                        mShowStateIV.setVisibility(View.VISIBLE);
                        mShowTitleTextView.setText("Connected Device");
                        Log.d(TAG, "Title text updated to: Connected Device");
                        break;
                }
            }
            if (BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(action)) {
                if (intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1) == BluetoothDevice.BOND_BONDED) {
                    showMessage("Device Bonded");
                    mService.connectToGattServer();
                }
            }
            if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(action)) {
                if (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1) == BluetoothAdapter.STATE_ON) {
                    if (mService != null) {
                        mService.connectToGattServer();
                    }
                }
                if (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1) == BluetoothAdapter.STATE_OFF) {
                    showMessage("Bluetooth OFF");
                }
            }
        }
    };

    private static IntentFilter makeGattUpdateIntentFilter() {
        final IntentFilter intentFilter = new IntentFilter();
        intentFilter.addAction(Constants.ACTION_DATA_SOURCE);
        intentFilter.addAction(Constants.ACTION_NOTIFICATION_SOURCE);
        intentFilter.addAction(Constants.ACTION_STATE_INFO);
        intentFilter.addAction(Constants.ACTION_DEVICE_FOUND);
        intentFilter.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
        intentFilter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        return intentFilter;
    }

    private void showMessage(String message){
        Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
    }

    private void showApiKeyInputDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Set Notification API Key");

        final EditText input = new EditText(this);
        input.setHint("Enter your Bark API Key (e.g., GfaMZkfgz...)");
        // Load existing key if any
        SharedPreferences prefs = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE);
        String currentApiKey = prefs.getString(Constants.PREF_API_KEY, "");
        input.setText(currentApiKey);

        builder.setView(input);

        builder.setPositiveButton("Save", (dialog, which) -> {
            String newApiKey = input.getText().toString();
            prefs.edit().putString(Constants.PREF_API_KEY, newApiKey).apply();
            showMessage("API Key saved!");
            Log.d(TAG, "API Key saved: " + newApiKey);
        });
        builder.setNegativeButton("Cancel", (dialog, which) -> dialog.cancel());

        builder.show();
    }

    private class MyOnClickListener implements View.OnClickListener {

        @Override
        public void onClick(View view) {
            int id = view.getId();
            if (id == R.id.connect_gatt_btn) {
                Log.d(TAG, "Connect button clicked");
                Toast.makeText(MainActivity.this, "start scan", Toast.LENGTH_SHORT).show();
                scannedDeviceList.clear();
                Log.d(TAG, "Cleared device list");

                if (mService != null) {
                    Log.d(TAG, "Starting scan via service");
                    mService.startLeScan();
                    showDeviceSelectionDialog();
                } else {
                    Log.e(TAG, "Service is null, cannot start scan");
                    Toast.makeText(MainActivity.this, "Service not ready", Toast.LENGTH_SHORT).show();
                }
            } else if (id == R.id.bt_devices_btn) {
                Log.d(TAG, "BT devices button clicked");
                showConnectedDevicesDialog();
            } else if (id == R.id.settings_btn) {
                Log.d(TAG, "Settings button clicked");
                new OverlaySettingsDialog(MainActivity.this).show();
            } else if (id == R.id.car_status_btn) {
                Log.d(TAG, "Car status button clicked");
                startActivity(new Intent(MainActivity.this, CarStatusActivity.class));
            }
        }
    }

    /**
     * Add a scanned device, or update its name when a better name arrives
     * (e.g. "Unknown Device" replaced by the real/Chinese name from the
     * advertisement). Always runs on the UI thread.
     */
    private void upsertScannedDevice(ScannedDevice device) {
        int existing = -1;
        for (int i = 0; i < scannedDeviceList.size(); i++) {
            if (scannedDeviceList.get(i).getAddress().equals(device.getAddress())) {
                existing = i;
                break;
            }
        }
        if (existing < 0) {
            scannedDeviceList.add(device);
            Log.d(TAG, "Device added: " + device.getName() + ". List size: " + scannedDeviceList.size());
        } else {
            ScannedDevice old = scannedDeviceList.get(existing);
            boolean oldUnknown = old.getName() == null || old.getName().isEmpty()
                    || old.getName().startsWith("Unknown Device")
                    || old.getName().startsWith("BLE 设备");
            boolean newUsable = device.getName() != null
                    && !device.getName().startsWith("Unknown Device")
                    && !device.getName().startsWith("BLE 设备");
            if (oldUnknown && newUsable) {
                scannedDeviceList.set(existing, device);
                Log.d(TAG, "Device name updated: " + device.getAddress() + " -> " + device.getName());
            } else {
                return; // nothing changed, skip notify
            }
        }
        if (deviceListAdapter != null) {
            deviceListAdapter.notifyDataSetChanged();
        }
    }

    private void showDeviceSelectionDialog() {
        Log.d(TAG, "showDeviceSelectionDialog: current device list size = " + scannedDeviceList.size());

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("选择蓝牙设备（扫描中…）");
        builder.setCancelable(false);

        // Create a layout with ListView and empty view
        android.widget.LinearLayout layout = new android.widget.LinearLayout(this);
        layout.setOrientation(android.widget.LinearLayout.VERTICAL);
        layout.setPadding(20, 20, 20, 20);

        TextView emptyView = new TextView(this);
        emptyView.setText("Scanning for devices...\nPlease wait.");
        emptyView.setGravity(android.view.Gravity.CENTER);
        emptyView.setPadding(20, 40, 20, 40);
        emptyView.setTextSize(20);
        layout.addView(emptyView);

        ListView listView = new ListView(this);
        deviceListAdapter = new DeviceListAdapter(this, scannedDeviceList);
        listView.setAdapter(deviceListAdapter);
        listView.setEmptyView(emptyView);
        layout.addView(listView);

        listView.setOnItemClickListener((parent, view, position, id) -> {
            ScannedDevice device = scannedDeviceList.get(position);
            Log.d(TAG, "Selected device: " + device.getName() + " - " + device.getAddress());
            mService.stopLeScan();
            mService.connectToDevice(device.getAddress());
            if (deviceSelectionDialog != null) {
                deviceSelectionDialog.dismiss();
                deviceSelectionDialog = null;
            }
            showMessage("Connecting to " + device.getName());
        });

        builder.setView(layout);
        builder.setPositiveButton("取消扫描", (dialog, which) -> {
            Log.d(TAG, "Scan cancelled by user");
            mService.stopLeScan();
            if (deviceSelectionDialog != null) {
                deviceSelectionDialog.dismiss();
                deviceSelectionDialog = null;
            }
        });

        deviceSelectionDialog = builder.create();
        deviceSelectionDialog.show();
        CarUi.styleDialog(deviceSelectionDialog);
    }

    private class DeviceListAdapter extends ArrayAdapter<ScannedDevice> {
        public DeviceListAdapter(Context context, List<ScannedDevice> devices) {
            super(context, 0, devices);
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            ScannedDevice device = getItem(position);

            if (convertView == null) {
                convertView = LayoutInflater.from(getContext()).inflate(R.layout.device_list_item, parent, false);
            }

            TextView deviceName = convertView.findViewById(R.id.device_name);
            TextView deviceAddress = convertView.findViewById(R.id.device_address);

            deviceName.setText(device.getName());
            deviceAddress.setText(device.getAddress());

            return convertView;
        }
    }

}

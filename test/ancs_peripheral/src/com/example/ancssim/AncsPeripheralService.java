package com.example.ancssim;

import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattServer;
import android.bluetooth.BluetoothGattServerCallback;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;
import android.os.ParcelUuid;
import android.util.Log;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Simulated iPhone ANCS peripheral running inside WSA.
 * Advertises the ANCS service, accepts a GATT connection, pushes a fake
 * Notification Source event on subscription, and answers GetNotificationAttributes.
 */
public class AncsPeripheralService extends Service {
    private static final String TAG = "AncsSim";

    static final UUID SVC_NS = UUID.fromString("7905F431-B5CE-4E99-A40F-4B1E122D00D0");
    static final UUID CHR_NS = UUID.fromString("9FBF120D-6301-42D9-8C58-25E699A21DBD");
    static final UUID CHR_CP = UUID.fromString("69D1D8F3-45E1-49A8-9821-9BBDFDAAD9D9");
    static final UUID CHR_DS = UUID.fromString("22EAC6E9-24D6-4BB5-BE44-B36ACE7C7BFB");
    static final UUID CCCD   = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

    private BluetoothAdapter adapter;
    private BluetoothGattServer gattServer;
    private BluetoothLeAdvertiser advertiser;
    private BluetoothDevice connectedDevice;
    private BluetoothGattCharacteristic nsChar, cpChar, dsChar;
    private boolean notificationPushed = false;

    @Override
    public void onCreate() {
        super.onCreate();
        Log.d(TAG, "onCreate");
        startForegroundNotification();
        BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        adapter = bm.getAdapter();
        if (adapter == null) { Log.e(TAG, "No Bluetooth adapter"); stopSelf(); return; }

        nsChar = new BluetoothGattCharacteristic(CHR_NS,
                BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                BluetoothGattCharacteristic.PERMISSION_READ);
        nsChar.addDescriptor(new BluetoothGattDescriptor(CCCD,
                BluetoothGattDescriptor.PERMISSION_READ | BluetoothGattDescriptor.PERMISSION_WRITE));

        cpChar = new BluetoothGattCharacteristic(CHR_CP,
                BluetoothGattCharacteristic.PROPERTY_WRITE | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
                BluetoothGattCharacteristic.PERMISSION_WRITE);

        dsChar = new BluetoothGattCharacteristic(CHR_DS,
                BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                BluetoothGattCharacteristic.PERMISSION_READ);
        dsChar.addDescriptor(new BluetoothGattDescriptor(CCCD,
                BluetoothGattDescriptor.PERMISSION_READ | BluetoothGattDescriptor.PERMISSION_WRITE));

        BluetoothGattService ancs = new BluetoothGattService(SVC_NS, BluetoothGattService.SERVICE_TYPE_PRIMARY);
        ancs.addCharacteristic(nsChar);
        ancs.addCharacteristic(cpChar);
        ancs.addCharacteristic(dsChar);

        gattServer = bm.openGattServer(this, gattCallback);
        gattServer.addService(ancs);
        Log.d(TAG, "ANCS GATT service added");

        startAdvertising();
    }

    private void startAdvertising() {
        advertiser = adapter.getBluetoothLeAdvertiser();
        if (advertiser == null) { Log.e(TAG, "No BLE advertiser"); return; }

        AdvertiseSettings settings = new AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setConnectable(true)
                .setTimeout(0)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                .build();

        AdvertiseData data = new AdvertiseData.Builder()
                .setIncludeDeviceName(true)
                .addServiceUuid(new ParcelUuid(SVC_NS))
                .build();

        advertiser.startAdvertising(settings, data, new AdvertiseCallback() {
            @Override public void onStartSuccess(AdvertiseSettings settingsInEffect) {
                Log.d(TAG, "Advertising started as 'ANCS-Simulator'");
            }
            @Override public void onStartFailure(int errorCode) {
                Log.e(TAG, "Advertise failed: " + errorCode);
            }
        });
    }

    private void startForegroundNotification() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            android.app.NotificationChannel ch = new android.app.NotificationChannel(
                    "ancs_sim", "ANCS Simulator", android.app.NotificationManager.IMPORTANCE_LOW);
            ((android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE))
                    .createNotificationChannel(ch);
        }
        android.app.Notification.Builder b;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            b = new android.app.Notification.Builder(this, "ancs_sim");
        } else {
            b = new android.app.Notification.Builder(this);
        }
        startForeground(1001, b.setContentTitle("ANCS Simulator")
                .setContentText("Fake iPhone advertising...")
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .build());
    }

    private final BluetoothGattServerCallback gattCallback = new BluetoothGattServerCallback() {
        @Override
        public void onConnectionStateChange(BluetoothDevice device, int status, int newState) {
            Log.d(TAG, "connection state=" + newState + " dev=" + device.getAddress());
            if (newState == BluetoothGatt.STATE_CONNECTED) {
                connectedDevice = device;
            } else if (newState == BluetoothGatt.STATE_DISCONNECTED) {
                connectedDevice = null;
                notificationPushed = false;
            }
        }

        @Override
        public void onDescriptorWriteRequest(BluetoothDevice device, int requestId,
                BluetoothGattDescriptor descriptor, boolean preparedWrite, boolean responseNeeded,
                int offset, byte[] value) {
            Log.d(TAG, "descriptor write " + descriptor.getUuid() + " value=" + value.length);
            if (responseNeeded) {
                gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null);
            }
            if (descriptor.getCharacteristic().getUuid().equals(CHR_NS)
                    && value.length > 0 && value[0] == 1 && !notificationPushed) {
                notificationPushed = true;
                // 8-byte NS packet: EventID=0 (Added), Flags=0, Category=4 (Social), Count=1, UID=0x1234 LE
                byte[] nsPacket = { 0x00, 0x00, 0x04, 0x01, 0x34, 0x12, 0x00, 0x00 };
                nsChar.setValue(nsPacket);
                gattServer.notifyCharacteristicChanged(device, nsChar, false);
                Log.d(TAG, "Pushed NS event uid=0x1234");
            }
        }

        @Override
        public void onCharacteristicWriteRequest(BluetoothDevice device, int requestId,
                BluetoothGattCharacteristic characteristic, boolean preparedWrite,
                boolean responseNeeded, int offset, byte[] value) {
            Log.d(TAG, "CP write len=" + value.length);
            if (responseNeeded) {
                gattServer.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null);
            }
            if (characteristic.getUuid().equals(CHR_CP) && value.length >= 5) {
                byte[] uid = { value[1], value[2], value[3], value[4] };
                byte[] title = "ANCS Simulator".getBytes(StandardCharsets.UTF_8);
                byte[] msg = "Hello from simulated iPhone! 测试成功".getBytes(StandardCharsets.UTF_8);

                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                out.write(0x00);                             // CommandID response
                out.write(uid, 0, 4);
                out.write(0x01);                             // Title attribute
                out.write(title.length & 0xFF);
                out.write((title.length >> 8) & 0xFF);
                out.write(title, 0, title.length);
                out.write(0x03);                             // Message attribute
                out.write(msg.length & 0xFF);
                out.write((msg.length >> 8) & 0xFF);
                out.write(msg, 0, msg.length);
                byte[] dsPacket = out.toByteArray();

                dsChar.setValue(dsPacket);
                gattServer.notifyCharacteristicChanged(device, dsChar, false);
                Log.d(TAG, "Sent DS response len=" + dsPacket.length);
            }
        }
    };

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onDestroy() {
        if (advertiser != null) advertiser.stopAdvertising(new AdvertiseCallback() {});
        if (gattServer != null) gattServer.close();
        super.onDestroy();
    }
}

package com.oxygenlost.notibridge;

import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.os.Build;
import android.os.ParcelUuid;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reads Bluetooth devices currently connected to the head unit from the
 * system Bluetooth stack (GATT / A2DP / HFP / HID / PBAP / MAP ...), plus
 * bonded devices, so the user can tell why the app shows "No Device" when
 * system Bluetooth says "Connected", and connect directly to the iPhone
 * without depending on BLE advertising scans.
 */
public class ConnectedDevicesDialog {
    public interface Callback {
        void onDeviceSelected(String address, String name);
        void onRequestBleScan();
    }

    private final Activity activity;
    private final Callback callback;
    private final String lastGattHint;

    private static class DeviceInfo {
        final BluetoothDevice device;
        final List<String> profiles = new ArrayList<>();
        boolean connected;
        boolean bonded;
        String uuidSummary = "";

        DeviceInfo(BluetoothDevice device) {
            this.device = device;
        }
    }

    public ConnectedDevicesDialog(Activity activity, Callback callback, String lastGattHint) {
        this.activity = activity;
        this.callback = callback;
        this.lastGattHint = lastGattHint;
    }

    public void show() {
        Map<String, DeviceInfo> devices = collectDevices();
        int connectedCount = 0;
        int bondedCount = 0;
        for (DeviceInfo info : devices.values()) {
            if (info.connected) connectedCount++;
            if (info.bonded) bondedCount++;
        }

        ScrollView scroll = new ScrollView(activity);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = 20;
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        StringBuilder header = new StringBuilder();
        header.append("系统已连接 ").append(connectedCount).append(" 台，已配对 ").append(bondedCount).append(" 台");
        if (!TextUtils.isEmpty(lastGattHint)) {
            header.append("\n最近 ANCS GATT 状态：").append(lastGattHint);
        }
        header.append("\n点击任一设备直接尝试 ANCS 连接（无需 BLE 扫描）");
        root.addView(label(activity, header.toString(), true));

        // ---- Section 1: currently connected devices ----
        root.addView(label(activity, "① 当前已连接蓝牙设备 (Connected)", false));
        int connectedRows = 0;
        for (DeviceInfo info : devices.values()) {
            if (!info.connected) continue;
            root.addView(deviceRow(info));
            connectedRows++;
        }
        if (connectedRows == 0) {
            root.addView(emptyRow(activity, "（系统未报告已连接的蓝牙设备）"));
        }

        // ---- Section 2: bonded devices ----
        root.addView(label(activity, "② 已配对设备 (Bonded / Paired)", false));
        int bondedRows = 0;
        for (DeviceInfo info : devices.values()) {
            if (info.connected || !info.bonded) continue;
            root.addView(deviceRow(info));
            bondedRows++;
        }
        if (bondedRows == 0) {
            root.addView(emptyRow(activity, "（无已配对设备）"));
        }

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("当前蓝牙设备 (Bluetooth Devices)")
                .setView(scroll)
                .setPositiveButton("关闭", null)
                .setNeutralButton("BLE 扫描", (d, which) -> {
                    if (callback != null) callback.onRequestBleScan();
                })
                .create();
        dialog.show();
        CarUi.styleDialog(dialog);
    }

    private Map<String, DeviceInfo> collectDevices() {
        Map<String, DeviceInfo> result = new LinkedHashMap<>();
        BluetoothManager manager = null;
        BluetoothAdapter adapter = null;
        try {
            manager = (BluetoothManager) activity.getSystemService(Context.BLUETOOTH_SERVICE);
            if (manager != null) adapter = manager.getAdapter();
        } catch (Exception ignored) {
        }

        if (manager != null) {
            for (int profile : BtProfiles.ALL) {
                List<BluetoothDevice> list = null;
                try {
                    list = manager.getConnectedDevices(profile);
                } catch (Exception ignored) {
                }
                if (list == null) continue;
                for (BluetoothDevice device : list) {
                    if (device == null || device.getAddress() == null) continue;
                    DeviceInfo info = getOrCreate(result, device);
                    info.connected = true;
                    String name = BtProfiles.name(profile);
                    if (!info.profiles.contains(name)) info.profiles.add(name);
                }
            }
        }

        if (adapter != null) {
            try {
                for (BluetoothDevice device : adapter.getBondedDevices()) {
                    if (device == null || device.getAddress() == null) continue;
                    DeviceInfo info = getOrCreate(result, device);
                    info.bonded = true;
                }
            } catch (Exception ignored) {
            }
        }

        for (DeviceInfo info : result.values()) {
            info.uuidSummary = summarizeUuids(info.device);
        }
        return result;
    }

    private static DeviceInfo getOrCreate(Map<String, DeviceInfo> map, BluetoothDevice device) {
        String addr = device.getAddress();
        DeviceInfo info = map.get(addr);
        if (info == null) {
            info = new DeviceInfo(device);
            map.put(addr, info);
        }
        return info;
    }

    private View deviceRow(final DeviceInfo info) {
        String name = safeName(info.device);
        String addr = info.device.getAddress();
        StringBuilder sb = new StringBuilder();
        sb.append(name).append("  ·  ").append(addr);
        if (info.connected) {
            sb.append("\n已连接: ").append(TextUtils.join(", ", info.profiles));
        } else {
            sb.append("\n未连接");
        }
        sb.append(info.bonded ? "  |  已配对" : "  |  未配对");
        if (!TextUtils.isEmpty(info.uuidSummary)) {
            sb.append("\n").append(info.uuidSummary);
        } else if (isLikelyIphone(name)) {
            sb.append("\n可能为 iPhone：请确保「共享系统通知」已开启");
        }
        sb.append("\n▶ 点击尝试 ANCS 连接");

        TextView tv = new TextView(activity);
        tv.setText(sb.toString());
        tv.setTextSize(14);
        tv.setTextColor(androidx.core.content.ContextCompat.getColor(activity, R.color.list_primary_text));
        int p = 14;
        tv.setPadding(p, p, p, p);
        tv.setTextSize(18);
        tv.setBackgroundColor(androidx.core.content.ContextCompat.getColor(activity, R.color.card_divider_bg));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 10;
        tv.setLayoutParams(lp);
        tv.setOnClickListener(v -> {
            try {
                if (callback != null) callback.onDeviceSelected(addr, name);
            } catch (Exception e) {
                Toast.makeText(activity, "连接失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });
        return tv;
    }

    private static String summarizeUuids(BluetoothDevice device) {
        try {
            ParcelUuid[] uuids = device.getUuids();
            if (uuids == null || uuids.length == 0) return "";
            boolean hasAncs = false;
            for (ParcelUuid pu : uuids) {
                if (pu != null && Constants.service_ancs.equalsIgnoreCase(pu.getUuid().toString())) {
                    hasAncs = true;
                    break;
                }
            }
            if (hasAncs) return "UUID 含 ANCS 服务 (" + Constants.service_ancs.substring(0, 8) + "…)";
            return "服务 UUID: " + uuids.length + " 项";
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String safeName(BluetoothDevice device) {
        try {
            String name = device.getName();
            if (!TextUtils.isEmpty(name)) return name;
        } catch (Exception ignored) {
        }
        return "未知设备";
    }

    private static boolean isLikelyIphone(String name) {
        if (TextUtils.isEmpty(name)) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.contains("iphone") || lower.contains("ipad") || lower.contains("apple");
    }

    private static TextView label(Context c, String text, boolean header) {
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextSize(header ? 17 : 19);
        tv.setPadding(0, header ? 6 : 20, 0, 8);
        tv.setTextColor(androidx.core.content.ContextCompat.getColor(c, R.color.dialog_label_text));
        tv.setGravity(Gravity.START);
        return tv;
    }

    private static TextView emptyRow(Context c, String text) {
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextSize(16);
        tv.setPadding(10, 8, 10, 8);
        tv.setTextColor(androidx.core.content.ContextCompat.getColor(c, R.color.list_secondary_text));
        return tv;
    }
}

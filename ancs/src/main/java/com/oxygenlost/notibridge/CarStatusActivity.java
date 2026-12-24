package com.oxygenlost.notibridge;

import android.app.ActivityManager;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import java.util.List;

/**
 * Car head unit status & keep-alive self-check page.
 * Gives the driver one-tap access to every permission and ROM setting needed
 * for reliable boot auto-start and background notification delivery.
 */
public class CarStatusActivity extends AppCompatActivity {
    private static final String TAG = "CarStatusActivity";
    private static final int REQ_PERMISSIONS = 4101;

    private TextView mSummary;
    private CheckBox mForceAudioSwitch;
    private LinearLayout mRowOverlay, mRowBattery, mRowAutostart, mRowBluetooth, mRowNotification;
    private boolean mAncsConnected = false;

    private final BroadcastReceiver mStatusReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (Constants.ACTION_STATE_INFO.equals(action)) {
                String state = intent.getStringExtra("state");
                mAncsConnected = Constants.CONNECT_SUCCESS.equals(state);
                refresh();
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_car_status);
        mSummary = findViewById(R.id.status_summary);
        mForceAudioSwitch = findViewById(R.id.force_audio_switch);
        mForceAudioSwitch.setChecked(LeService.isForceAudioDevice(this));
        mForceAudioSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            LeService.setForceAudioDevice(CarStatusActivity.this, isChecked);
            Toast.makeText(CarStatusActivity.this,
                    isChecked ? "已开启：ANCS 只使用音频蓝牙设备" : "已关闭：允许回退到 BLE 地址",
                    Toast.LENGTH_SHORT).show();
            LeService.requestReconnect(CarStatusActivity.this);
            refresh();
        });
        mRowOverlay = findViewById(R.id.row_overlay);
        mRowBattery = findViewById(R.id.row_battery);
        mRowAutostart = findViewById(R.id.row_autostart);
        mRowBluetooth = findViewById(R.id.row_bluetooth);
        mRowNotification = findViewById(R.id.row_notification);

        findViewById(R.id.btn_restart_service).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                KeepAliveManager.cancelAll(CarStatusActivity.this);
                KeepAliveManager.startService(CarStatusActivity.this);
                KeepAliveManager.scheduleHeartbeat(CarStatusActivity.this);
                LeService.requestReconnect(CarStatusActivity.this);
                Toast.makeText(CarStatusActivity.this, "保活服务已启动", Toast.LENGTH_SHORT).show();
                refresh();
            }
        });
        findViewById(R.id.btn_overlay_settings).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                new OverlaySettingsDialog(CarStatusActivity.this).show();
            }
        });
        findViewById(R.id.btn_stop_service).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                LeService.stopExplicitly(CarStatusActivity.this);
                Toast.makeText(CarStatusActivity.this, "服务已停止（不会自动重启）", Toast.LENGTH_SHORT).show();
                refresh();
            }
        });
        findViewById(R.id.btn_clear_last_device).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
                        .edit().remove(Constants.PREF_LAST_DEVICE_ADDRESS).apply();
                Toast.makeText(CarStatusActivity.this, "已清除上次配对设备", Toast.LENGTH_SHORT).show();
                refresh();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter f = new IntentFilter(Constants.ACTION_STATE_INFO);
        LocalBroadcastManager.getInstance(this).registerReceiver(mStatusReceiver, f);
        refresh();
    }

    @Override
    protected void onPause() {
        LocalBroadcastManager.getInstance(this).unregisterReceiver(mStatusReceiver);
        super.onPause();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        refresh();
    }

    private void refresh() {
        boolean serviceRunning = isServiceRunning();
        boolean btOn = isBluetoothOn();
        android.content.SharedPreferences prefs = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE);
        boolean ancsReady = prefs.getBoolean("ancs_connected", false);
        mAncsConnected = ancsReady && serviceRunning;
        String lastDevice = prefs.getString(Constants.PREF_LAST_DEVICE_ADDRESS, "");
        mSummary.setText(
                "保活服务：" + (serviceRunning ? "✅ 运行中" : "❌ 未运行") + "\n"
                + "蓝牙开关：" + (btOn ? "✅ 已开启" : "❌ 未开启") + "\n"
                + "ANCS 连接：" + (mAncsConnected ? "✅ 已连接 iPhone" : "⏳ 等待 iPhone") + "\n"
                + "上次设备：" + (lastDevice == null || lastDevice.isEmpty() ? "（尚未配对）" : lastDevice));
        String audioAddr = getConnectedAudioAddress();
        mSummary.setText(mSummary.getText().toString()
                + "\n音频蓝牙：" + (audioAddr == null ? "（未连接 A2DP/通话设备）" : audioAddr)
                + "\n强制音频模式：" + (LeService.isForceAudioDevice(this) ? "✅ 已开启" : "关闭（允许 BLE 回退）"));

        setupRow(mRowOverlay, "悬浮窗权限",
                Settings.canDrawOverlays(this),
                "显示在其他应用上方", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        try {
                            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:" + getPackageName())));
                        } catch (Exception e) {
                            toast("无法打开悬浮窗设置");
                        }
                    }
                });

        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
        final boolean batteryExempt = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        setupRow(mRowBattery, "电池优化白名单", batteryExempt,
                "设为「不优化」", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        LeService.requestBatteryOptimizationExemption(CarStatusActivity.this);
                    }
                });

        // There is no public API to query OEM auto-start permission; show as
        // an actionable entry rather than a misleading green check.
        setupRow(mRowAutostart, "应用自启动（车机 ROM）", false,
                "打开应用详情", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        try {
                            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + getPackageName())));
                            toast("请在此页开启「自启动 / 允许后台运行」");
                        } catch (Exception e) {
                            toast("无法打开应用详情");
                        }
                    }
                });

        boolean bleOk = true;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            bleOk = ContextCompat.checkSelfPermission(this, android.Manifest.permission.BLUETOOTH_SCAN)
                    == PackageManager.PERMISSION_GRANTED
                    && ContextCompat.checkSelfPermission(this, android.Manifest.permission.BLUETOOTH_CONNECT)
                    == PackageManager.PERMISSION_GRANTED
                    && ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION)
                    == PackageManager.PERMISSION_GRANTED;
        } else {
            bleOk = ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION)
                    == PackageManager.PERMISSION_GRANTED;
        }
        final boolean bleGranted = bleOk;
        setupRow(mRowBluetooth, "蓝牙与定位权限", bleOk && btOn,
                bleOk ? "打开蓝牙" : "授予权限", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (!bleGranted) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                ActivityCompat.requestPermissions(CarStatusActivity.this, new String[]{
                                        android.Manifest.permission.BLUETOOTH_SCAN,
                                        android.Manifest.permission.BLUETOOTH_CONNECT,
                                        android.Manifest.permission.ACCESS_FINE_LOCATION
                                }, REQ_PERMISSIONS);
                            } else {
                                ActivityCompat.requestPermissions(CarStatusActivity.this, new String[]{
                                        android.Manifest.permission.ACCESS_FINE_LOCATION
                                }, REQ_PERMISSIONS);
                            }
                        } else {
                            try {
                                startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), 42);
                            } catch (Exception e) {
                                toast("无法打开蓝牙设置");
                            }
                        }
                    }
                });

        boolean notifOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
        setupRow(mRowNotification, "通知权限", notifOk,
                "开启通知", new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            ActivityCompat.requestPermissions(CarStatusActivity.this,
                                    new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, REQ_PERMISSIONS);
                        } else {
                            try {
                                Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
                                startActivity(i);
                            } catch (Exception e) {
                                toast("无法打开通知设置");
                            }
                        }
                    }
                });
    }

    private void setupRow(LinearLayout row, String title, boolean ok, String actionText,
                          View.OnClickListener action) {
        row.removeAllViews();
        if (!ok) {
            Button btn = new Button(this);
            btn.setText(actionText);
            btn.setTextSize(16);
            btn.setTextColor(0xFFFFFFFF);
            btn.setBackgroundResource(0);
            btn.setBackgroundColor(0xFF2A6EBB);
            btn.setMinHeight(56);
            btn.setMinWidth(160);
            btn.setPadding(20, 12, 20, 12);
            btn.setOnClickListener(action);
            row.addView(btn);
        }

        TextView tv = new TextView(this);
        tv.setText((ok ? "✅ " : "⚠️ ") + title);
        tv.setTextSize(19);
        tv.setTextColor(ok ? 0xFF8BE0A4 : 0xFFFFCC80);
        tv.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = 16;
        tv.setLayoutParams(lp);
        row.addView(tv);
    }

    private boolean isServiceRunning() {
        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return false;
            List<ActivityManager.RunningServiceInfo> services = am.getRunningServices(100);
            for (ActivityManager.RunningServiceInfo info : services) {
                if (LeService.class.getName().equals(info.service.getClassName())) return true;
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private boolean isBluetoothOn() {
        try {
            BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothAdapter a = bm != null ? bm.getAdapter() : null;
            return a != null && a.isEnabled();
        } catch (Exception e) {
            return false;
        }
    }

    private String getConnectedAudioAddress() {
        try {
            BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
            if (bm == null) return null;
            int[] profiles = {BluetoothProfile.A2DP, BluetoothProfile.HEADSET};
            for (int profile : profiles) {
                List<BluetoothDevice> list = bm.getConnectedDevices(profile);
                if (list != null && !list.isEmpty() && list.get(0) != null) {
                    return list.get(0).getAddress();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }
}

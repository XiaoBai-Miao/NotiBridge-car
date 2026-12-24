package com.oxygenlost.notibridge;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/**
 * Boot / heartbeat / restart receiver.
 *
 * Handles:
 *   - BOOT_COMPLETED, LOCKED_BOOT_COMPLETED, QUICKBOOT_POWERON,
 *     MY_PACKAGE_REPLACED, USER_UNLOCKED
 *   - KeepAliveManager.ACTION_HEARTBEAT (periodic 30s watchdog)
 *   - KeepAliveManager.ACTION_RESTART (delayed restart after kill / task removal)
 */
public class KeepAliveReceiver extends BroadcastReceiver {
    private static final String TAG = "KeepAliveReceiver";

    @Override
    public void onReceive(final Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        final String action = intent.getAction();
        Log.d(TAG, "Received: " + action);

        final PendingResult result = goAsync();
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                try {
                    handleEvent(context, action);
                } catch (Exception e) {
                    Log.e(TAG, "handle error: " + e.getMessage());
                } finally {
                    result.finish();
                }
            }
        });
    }

    /** Entry point shared with BootReceiver for legacy boot actions. */
    public static void handleEvent(Context context, String action) {
        boolean isBoot = Intent.ACTION_BOOT_COMPLETED.equals(action)
                || "android.intent.action.LOCKED_BOOT_COMPLETED".equals(action)
                || "android.intent.action.QUICKBOOT_POWERON".equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                || Intent.ACTION_USER_UNLOCKED.equals(action);

        boolean isHeartbeat = KeepAliveManager.ACTION_HEARTBEAT.equals(action);
        boolean isRestart = KeepAliveManager.ACTION_RESTART.equals(action);

        if (!isBoot && !isHeartbeat && !isRestart) return;

        // Always ensure the foreground service is running, even before the
        // first iPhone is paired: the service itself owns the reconnect logic.
        KeepAliveManager.startService(context);

        if (isBoot) {
            // Car head units often finish enabling Bluetooth a few seconds
            // after BOOT_COMPLETED; schedule an extra kick to be safe.
            KeepAliveManager.scheduleRestart(context, 6000L);
        }

        // Re-arm the next heartbeat (Doze-aware on API 23+).
        KeepAliveManager.scheduleHeartbeat(context);

        // If Bluetooth is on but the service has not connected yet, nudge it.
        if (isHeartbeat || isRestart) {
            try {
                BluetoothManager bm = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
                BluetoothAdapter adapter = bm != null ? bm.getAdapter() : null;
                if (adapter != null && adapter.isEnabled()) {
                    LeService.requestReconnect(context);
                }
            } catch (Exception e) {
                Log.d(TAG, "Bluetooth check skipped: " + e.getMessage());
            }
        }
        Log.d(TAG, "Handled " + action + " (SDK " + Build.VERSION.SDK_INT + ")");
    }
}

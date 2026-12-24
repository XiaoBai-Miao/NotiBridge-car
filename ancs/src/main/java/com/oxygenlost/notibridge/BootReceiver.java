package com.oxygenlost.notibridge;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

/**
 * Auto-start on boot: restarts the ANCS foreground service after the device
 * reboots, so notifications keep flowing without user interaction.
 */
public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "BootReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (action == null) return;

        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || "android.intent.action.LOCKED_BOOT_COMPLETED".equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                || "android.intent.action.QUICKBOOT_POWERON".equals(action)) {

            Log.d(TAG, "Boot event received: " + action + ", starting ANCS service");

            // Only auto-start if we have a previously connected device
            SharedPreferences prefs = context.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE);
            String lastDevice = prefs.getString(Constants.PREF_LAST_DEVICE_ADDRESS, null);
            if (lastDevice == null || lastDevice.isEmpty()) {
                Log.d(TAG, "No previously connected device, skipping auto-start");
                return;
            }

            Intent serviceIntent = new Intent(context, LeService.class);
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(serviceIntent);
                } else {
                    context.startService(serviceIntent);
                }
                Log.d(TAG, "ANCS service started for auto-reconnect to " + lastDevice);
            } catch (Exception e) {
                Log.e(TAG, "Failed to start service: " + e.getMessage());
            }
        }
    }
}

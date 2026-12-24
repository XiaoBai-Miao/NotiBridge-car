package com.oxygenlost.notibridge;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.PowerManager;
import android.util.Log;

/**
 * Keep-alive coordinator for car head units.
 *
 * Car ROMs aggressively freeze background services and BLE GATT callbacks.
 * This class combines three mechanisms:
 *   1. PARTIAL_WAKE_LOCK while LeService is alive (CPU stays awake with screen off)
 *   2. AlarmManager heartbeat (re-scheduled with setAndAllowWhileIdle on API 23+)
 *      that wakes the app, re-launches LeService if missing, and triggers reconnect
 *   3. Delayed restart alarm used when the service is destroyed / removed from Recents
 */
public final class KeepAliveManager {
    private static final String TAG = "KeepAliveManager";

    public static final String ACTION_HEARTBEAT = "com.oxygenlost.notibridge.ACTION_HEARTBEAT";
    public static final String ACTION_RESTART = "com.oxygenlost.notibridge.ACTION_RESTART";

    /** Heartbeat period in milliseconds. 30s is safe on Android 9 and car ROMs. */
    private static final long HEARTBEAT_INTERVAL_MS = 30_000L;

    private static PowerManager.WakeLock sWakeLock;

    private KeepAliveManager() {
    }

    /** Acquire a partial wake lock for the lifetime of LeService. */
    public static synchronized void acquireWakeLock(Context context) {
        try {
            if (sWakeLock == null) {
                PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    sWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                            "NotiBridge:AncsKeepAlive");
                    sWakeLock.setReferenceCounted(false);
                }
            }
            if (sWakeLock != null && !sWakeLock.isHeld()) {
                sWakeLock.acquire();
                Log.d(TAG, "Partial WakeLock acquired");
            }
        } catch (Exception e) {
            Log.e(TAG, "acquireWakeLock failed: " + e.getMessage());
        }
    }

    public static synchronized void releaseWakeLock() {
        try {
            if (sWakeLock != null && sWakeLock.isHeld()) {
                sWakeLock.release();
                Log.d(TAG, "Partial WakeLock released");
            }
        } catch (Exception ignored) {
        }
    }

    /** Schedule the repeating heartbeat. Called on boot, service start and by the receiver. */
    public static void scheduleHeartbeat(Context context) {
        scheduleHeartbeat(context, HEARTBEAT_INTERVAL_MS);
    }

    public static void scheduleHeartbeat(Context context, long delayMs) {
        try {
            AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            PendingIntent pi = heartbeatPendingIntent(context);
            long triggerAt = System.currentTimeMillis() + Math.max(1000L, delayMs);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                // Doze-aware: allowed to fire even when the head unit is in low-power standby
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi);
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                am.setWindow(AlarmManager.RTC_WAKEUP, triggerAt, 10_000L, pi);
            } else {
                am.set(AlarmManager.RTC_WAKEUP, triggerAt, pi);
            }
            Log.d(TAG, "Heartbeat scheduled in " + delayMs + "ms");
        } catch (Exception e) {
            Log.e(TAG, "scheduleHeartbeat failed: " + e.getMessage());
        }
    }

    /** Schedule a one-shot service restart after delayMs (used on destroy / task removed). */
    public static void scheduleRestart(Context context, long delayMs) {
        try {
            AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            PendingIntent pi = PendingIntent.getBroadcast(
                    context, 2001, new Intent(context, KeepAliveReceiver.class).setAction(ACTION_RESTART),
                    pendingIntentFlags());
            long triggerAt = System.currentTimeMillis() + Math.max(500L, delayMs);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi);
            } else {
                am.set(AlarmManager.RTC_WAKEUP, triggerAt, pi);
            }
            Log.d(TAG, "Restart scheduled in " + delayMs + "ms");
        } catch (Exception e) {
            Log.e(TAG, "scheduleRestart failed: " + e.getMessage());
        }
    }

    public static void cancelAll(Context context) {
        try {
            AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            if (am != null) {
                am.cancel(heartbeatPendingIntent(context));
                am.cancel(PendingIntent.getBroadcast(context, 2001,
                        new Intent(context, KeepAliveReceiver.class).setAction(ACTION_RESTART),
                        pendingIntentFlags()));
            }
        } catch (Exception ignored) {
        }
    }

    /** Start LeService as a foreground service (API 26+ safe). */
    public static void startService(Context context) {
        Intent i = new Intent(context, LeService.class);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(i);
            } else {
                context.startService(i);
            }
            Log.d(TAG, "LeService start requested");
        } catch (Exception e) {
            Log.e(TAG, "startService failed: " + e.getMessage());
            scheduleRestart(context, 3000L);
        }
    }

    private static PendingIntent heartbeatPendingIntent(Context context) {
        return PendingIntent.getBroadcast(context, 2000,
                new Intent(context, KeepAliveReceiver.class).setAction(ACTION_HEARTBEAT),
                pendingIntentFlags());
    }

    private static int pendingIntentFlags() {
        return PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
    }
}

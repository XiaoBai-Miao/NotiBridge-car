package com.oxygenlost.notibridge;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Legacy boot receiver kept for compatibility with older car ROMs that only
 * deliver BOOT_COMPLETED to explicitly declared receivers. Delegates to
 * KeepAliveReceiver so behaviour stays consistent.
 */
public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "BootReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent != null ? intent.getAction() : null;
        if (action == null) return;
        Log.d(TAG, "Boot event received: " + action);
        KeepAliveReceiver.handleEvent(context, action);
    }
}

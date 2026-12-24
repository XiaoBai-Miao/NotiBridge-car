package com.oxygenlost.notibridge;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;

/**
 * Transparent activity used to present the notification bubble on a secondary
 * (HDMI / instrument cluster) display via ActivityOptions.setLaunchDisplayId.
 * Useful on Android 9 car head units that disallow TYPE_APPLICATION_OVERLAY
 * windows on the cluster display.
 */
public class OverlayDisplayActivity extends Activity {
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_MESSAGE = "message";
    public static final String EXTRA_CATEGORY = "category";
    public static final String EXTRA_DURATION = "duration";
    public static final String EXTRA_DISPLAY_ID = "display_id";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private View bubbleView;
    private boolean finishing;

    private final BroadcastReceiver hideReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            finishBubble();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.TRANSPARENT);

        int layoutId = getResources().getIdentifier("notification_overlay", "layout", getPackageName());
        bubbleView = LayoutInflater.from(this).inflate(layoutId, root, false);
        OverlayService.applyOverlayTheme(this, bubbleView);

        String title = getIntent().getStringExtra(EXTRA_TITLE);
        String message = getIntent().getStringExtra(EXTRA_MESSAGE);
        String category = getIntent().getStringExtra(EXTRA_CATEGORY);
        int displayId = getIntent().getIntExtra(EXTRA_DISPLAY_ID, -1);

        TextView titleView = bubbleView.findViewById(
                getResources().getIdentifier("overlay_title", "id", getPackageName()));
        TextView messageView = bubbleView.findViewById(
                getResources().getIdentifier("overlay_message", "id", getPackageName()));
        TextView categoryView = bubbleView.findViewById(
                getResources().getIdentifier("overlay_category", "id", getPackageName()));
        ImageView closeBtn = bubbleView.findViewById(
                getResources().getIdentifier("overlay_close", "id", getPackageName()));

        if (titleView != null) {
            titleView.setText(title != null && !title.isEmpty() ? title : "iPhone Notification");
        }
        if (messageView != null) {
            if (message != null && !message.isEmpty()) {
                messageView.setText(message);
                messageView.setVisibility(View.VISIBLE);
            } else {
                messageView.setVisibility(View.GONE);
            }
        }
        if (categoryView != null) {
            if (category != null && !category.isEmpty()) {
                categoryView.setText(category);
                categoryView.setVisibility(View.VISIBLE);
            } else {
                categoryView.setVisibility(View.GONE);
            }
        }
        if (closeBtn != null) {
            closeBtn.setOnClickListener(v -> {
                OverlayService.hide(OverlayDisplayActivity.this);
                finishBubble();
            });
        }

        int w = OverlayService.getWidth(this);
        int h = OverlayService.getHeight(this);
        if (w > 0) w = Math.max(320, w);
        if (h > 0) h = Math.max(120, h);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                w > 0 ? w : FrameLayout.LayoutParams.WRAP_CONTENT,
                h > 0 ? h : FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        lp.leftMargin = OverlayService.getX(this);
        lp.topMargin = OverlayService.getY(this);
        root.addView(bubbleView, lp);
        setContentView(root);

        scheduleAutoDismiss();
        android.util.Log.i("OverlayDisplayActivity", "created on displayId=" + displayId);
        LocalBroadcastManager.getInstance(this).registerReceiver(
                hideReceiver, new IntentFilter(OverlayService.ACTION_HIDE_ACTIVITY));
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        // Re-apply content and restart the dismiss timer; without this, a
        // reused activity kept the old preview on screen indefinitely.
        String title = intent.getStringExtra(EXTRA_TITLE);
        String message = intent.getStringExtra(EXTRA_MESSAGE);
        String category = intent.getStringExtra(EXTRA_CATEGORY);
        TextView titleView = bubbleView != null ? bubbleView.findViewById(
                getResources().getIdentifier("overlay_title", "id", getPackageName())) : null;
        TextView messageView = bubbleView != null ? bubbleView.findViewById(
                getResources().getIdentifier("overlay_message", "id", getPackageName())) : null;
        TextView categoryView = bubbleView != null ? bubbleView.findViewById(
                getResources().getIdentifier("overlay_category", "id", getPackageName())) : null;
        if (titleView != null) {
            titleView.setText(title != null && !title.isEmpty() ? title : "iPhone Notification");
        }
        if (messageView != null) {
            if (message != null && !message.isEmpty()) {
                messageView.setText(message);
                messageView.setVisibility(View.VISIBLE);
            } else {
                messageView.setVisibility(View.GONE);
            }
        }
        if (categoryView != null) {
            if (category != null && !category.isEmpty()) {
                categoryView.setText(category);
                categoryView.setVisibility(View.VISIBLE);
            } else {
                categoryView.setVisibility(View.GONE);
            }
        }
        scheduleAutoDismiss();
        android.util.Log.i("OverlayDisplayActivity", "onNewIntent refreshed preview");
    }

    private void scheduleAutoDismiss() {
        handler.removeCallbacksAndMessages(null);
        int duration = getIntent().getIntExtra(EXTRA_DURATION, OverlayService.getDuration(this));
        if (duration > 0) {
            handler.postDelayed(this::finishBubble, duration * 1000L);
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (bubbleView != null) {
            OverlayService.applyOverlayTheme(this, bubbleView);
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        try {
            LocalBroadcastManager.getInstance(this).unregisterReceiver(hideReceiver);
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }

    private void finishBubble() {
        if (finishing) return;
        finishing = true;
        finish();
        overridePendingTransition(0, 0);
    }
}

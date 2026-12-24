package com.oxygenlost.notibridge;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * Floating overlay service: displays an iPhone notification bubble on top of
 * the instrument cluster (or any chosen display), with configurable screen,
 * position, size, and auto-dismiss duration.
 *
 * All settings live in SharedPreferences ("overlay_prefs"), so the user can
 * configure and preview the overlay even while Bluetooth is disconnected.
 */
public class OverlayService extends Service {
    public static final String ACTION_SHOW = "com.oxygenlost.notibridge.action.SHOW_OVERLAY";
    public static final String ACTION_HIDE = "com.oxygenlost.notibridge.action.HIDE_OVERLAY";

    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_MESSAGE = "message";
    public static final String EXTRA_CATEGORY = "category";
    public static final String EXTRA_PREVIEW = "preview";
    public static final String EXTRA_STICKY = "sticky";

    public static final String PREFS = "overlay_prefs";
    public static final String KEY_ENABLED = "overlay_enabled";
    public static final String KEY_DURATION = "overlay_duration_seconds";
    public static final String KEY_DISPLAY_ID = "overlay_display_id";
    public static final String KEY_X = "overlay_x";
    public static final String KEY_Y = "overlay_y";
    public static final String KEY_WIDTH = "overlay_width";
    public static final String KEY_HEIGHT = "overlay_height";
    public static final String KEY_OPACITY = "overlay_opacity";
    public static final String KEY_CORNER_RADIUS = "overlay_corner_radius";
    public static final String KEY_ACTIVITY_MODE = "overlay_activity_mode";
    /** 0 = auto scale by target display width; otherwise multiplier in percent (100..300). */
    public static final String KEY_SCALE = "overlay_scale_percent";
    public static final String KEY_LAST_DISPLAY_ERROR = "overlay_last_display_error";
    public static final String ACTION_HIDE_ACTIVITY = "com.oxygenlost.notibridge.action.HIDE_ACTIVITY_OVERLAY";
    private static final String TAG = "OverlayService";

    private static final int DEFAULT_DURATION = 10;
    private static final int DEFAULT_X = 40;
    private static final int DEFAULT_Y = 60;
    private static final int DEFAULT_WIDTH = 0;   // 0 = WRAP_CONTENT
    private static final int DEFAULT_HEIGHT = 0;  // 0 = WRAP_CONTENT
    private static final int DEFAULT_OPACITY = 95;       // 0..100 percent of inner card
    private static final int DEFAULT_CORNER_RADIUS = 16; // dp
    private static final int DEFAULT_SCALE_PERCENT = 0;  // auto

    private WindowManager windowManager;
    private WindowManager activeWindowManager;
    private View overlayView;
    private WindowManager.LayoutParams params;
    private final Handler handler = new Handler(Looper.getMainLooper());

    public static void showFromNotifier(Context context, String title, String message, String category) {
        Intent intent = new Intent(context, OverlayService.class);
        intent.setAction(ACTION_SHOW);
        intent.putExtra(EXTRA_TITLE, title);
        intent.putExtra(EXTRA_MESSAGE, message);
        intent.putExtra(EXTRA_CATEGORY, category);
        try {
            context.startService(intent);
        } catch (Exception ignored) {
        }
    }

    public static void showPreview(Context context) {
        Intent intent = new Intent(context, OverlayService.class);
        intent.setAction(ACTION_SHOW);
        intent.putExtra(EXTRA_TITLE, "预览 · iPhone 通知");
        intent.putExtra(EXTRA_MESSAGE, "这是悬浮通知的显示效果，可调整屏幕、位置与大小");
        intent.putExtra(EXTRA_CATEGORY, "预览 PREVIEW");
        intent.putExtra(EXTRA_PREVIEW, true);
        context.startService(intent);
    }

    /** Live preview that stays on screen while the settings dialog is open. */
    public static void showStickyPreview(Context context) {
        Intent intent = new Intent(context, OverlayService.class);
        intent.setAction(ACTION_SHOW);
        intent.putExtra(EXTRA_TITLE, "预览 · iPhone 通知");
        intent.putExtra(EXTRA_MESSAGE, "这是悬浮通知的显示效果，可调整屏幕、位置与大小");
        intent.putExtra(EXTRA_CATEGORY, "预览 PREVIEW");
        intent.putExtra(EXTRA_PREVIEW, true);
        intent.putExtra(EXTRA_STICKY, true);
        context.startService(intent);
    }

    public static void hide(Context context) {
        Intent intent = new Intent(context, OverlayService.class);
        intent.setAction(ACTION_HIDE);
        context.startService(intent);
        androidx.localbroadcastmanager.content.LocalBroadcastManager.getInstance(context)
                .sendBroadcast(new Intent(ACTION_HIDE_ACTIVITY));
    }

    // ---- Static settings API (used by SettingsDialog) ----
    public static boolean isEnabled(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_ENABLED, true);
    }
    public static void setEnabled(Context context, boolean v) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_ENABLED, v).apply();
    }
    public static int getDuration(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY_DURATION, DEFAULT_DURATION);
    }
    public static void setDuration(Context context, int v) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(KEY_DURATION, Math.max(0, v)).apply();
    }
    public static int getDisplayId(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY_DISPLAY_ID, -1);
    }
    public static void setDisplayId(Context context, int v) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(KEY_DISPLAY_ID, v).apply();
    }
    public static int getX(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY_X, DEFAULT_X);
    }
    public static void setX(Context context, int v) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(KEY_X, v).apply();
    }
    public static int getY(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY_Y, DEFAULT_Y);
    }
    public static void setY(Context context, int v) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(KEY_Y, v).apply();
    }
    public static int getWidth(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY_WIDTH, DEFAULT_WIDTH);
    }
    public static void setWidth(Context context, int v) {
        // A too-small fixed width leaves no room for title/message rows;
        // 0 means WRAP_CONTENT, positive values must fit the bubble content.
        int safe = v <= 0 ? 0 : Math.max(320, v);
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(KEY_WIDTH, safe).apply();
    }
    public static int getHeight(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY_HEIGHT, DEFAULT_HEIGHT);
    }
    public static void setHeight(Context context, int v) {
        int safe = v <= 0 ? 0 : Math.max(120, v);
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(KEY_HEIGHT, safe).apply();
    }
    public static int getOpacity(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY_OPACITY, DEFAULT_OPACITY);
    }
    public static void setOpacity(Context context, int v) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(KEY_OPACITY, Math.max(0, Math.min(100, v))).apply();
    }
    public static int getCornerRadius(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY_CORNER_RADIUS, DEFAULT_CORNER_RADIUS);
    }

    public static void setCornerRadius(Context context, int v) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(KEY_CORNER_RADIUS, Math.max(0, Math.min(48, v))).apply();
    }

    public static int getScalePercent(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY_SCALE, DEFAULT_SCALE_PERCENT);
    }

    public static void setScalePercent(Context context, int v) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_SCALE, v).apply();
    }
    public static boolean isActivityMode(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_ACTIVITY_MODE, false);
    }
    public static void setActivityMode(Context context, boolean v) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_ACTIVITY_MODE, v).apply();
    }
    public static String getLastDisplayError(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_LAST_DISPLAY_ERROR, "");
    }
    public static void clearLastDisplayError(Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .remove(KEY_LAST_DISPLAY_ERROR).apply();
    }
    private static void recordDisplayError(Context context, String msg) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_LAST_DISPLAY_ERROR, msg).apply();
    }

    /**
     * LayoutParams.displayId is a hidden framework field; getField() misses it
     * on some OEM ROMs, which silently left the overlay on the default display.
     */
    private static boolean setDisplayIdField(WindowManager.LayoutParams p, int displayId) {
        try {
            java.lang.reflect.Field f = WindowManager.LayoutParams.class.getDeclaredField("displayId");
            f.setAccessible(true);
            f.setInt(p, displayId);
            return true;
        } catch (Throwable t) {
            android.util.Log.w(TAG, "LayoutParams.displayId field unavailable: " + t);
            return false;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        windowManager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_HIDE.equals(intent.getAction())) {
            hideOverlay();
            stopSelf();
            return START_NOT_STICKY;
        }
        boolean sticky = intent != null && intent.getBooleanExtra(EXTRA_STICKY, false);
        if (intent != null && ACTION_SHOW.equals(intent.getAction())) {
            showOverlay(
                    intent.getStringExtra(EXTRA_TITLE),
                    intent.getStringExtra(EXTRA_MESSAGE),
                    intent.getStringExtra(EXTRA_CATEGORY),
                    intent.getBooleanExtra(EXTRA_PREVIEW, false),
                    sticky);
        }
        if (!sticky) {
            int wait = Math.max(1, getDuration(this)) * 1000 + 5000;
            handler.postDelayed(this::stopSelf, wait);
        }
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Car head units can toggle day/night mode while the bubble is visible.
        if (overlayView != null) {
            applyOverlayTheme(overlayView);
        }
    }

    @Override
    public void onDestroy() {
        hideOverlay();
        super.onDestroy();
    }

    /**
     * Apply day/night colours from values/values-night resources plus the
     * user-configured inner opacity and corner radius.
     * Called on inflation and whenever the system uiMode changes.
     */
    public static void applyOverlayTheme(Context ctx, View root) {
        View card = findView(root, "overlay_card");
        View divider = findView(root, "overlay_divider");
        TextView titleView = findView(root, "overlay_title");
        TextView messageView = findView(root, "overlay_message");
        TextView categoryView = findView(root, "overlay_category");
        ImageView closeBtn = findView(root, "overlay_close");

        if (root != null) {
            // No dimming / semi-transparent outer layer: only the card itself is visible.
            root.setBackground(null);
        }
        if (card != null) {
            int base = androidx.core.content.ContextCompat.getColor(ctx, R.color.overlay_card_bg);
            int alpha = (getOpacity(ctx) * 255 + 50) / 100;
            int color = (alpha << 24) | (base & 0x00FFFFFF);
            float radiusDp = getCornerRadius(ctx);
            float radiusPx = radiusDp * ctx.getResources().getDisplayMetrics().density
                    * Math.max(1f, computeScale(ctx) * 0.75f);
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
            bg.setCornerRadius(radiusPx);
            bg.setColor(color);
            card.setBackground(bg);
        }
        if (divider != null) {
            divider.setBackgroundColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.overlay_divider_line));
        }
        if (titleView != null) {
            titleView.setTextColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.overlay_title_text));
        }
        if (messageView != null) {
            messageView.setTextColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.overlay_message_text));
        }
        if (categoryView != null) {
            categoryView.setTextColor(androidx.core.content.ContextCompat.getColor(ctx, R.color.overlay_category_text));
        }
        if (closeBtn != null && closeBtn.getDrawable() != null) {
            closeBtn.getDrawable().setColorFilter(
                    androidx.core.content.ContextCompat.getColor(ctx, R.color.overlay_close_tint),
                    android.graphics.PorterDuff.Mode.SRC_IN);
        }
        applyOverlayScale(ctx, root);
    }

    /**
     * Scale bubble typography and padding to the target display.
     * A 12.3" 1920x720 car screen gets ~2x text/padding automatically so the
     * notification is readable from the driver's seat; users can override with
     * an explicit percentage in settings (0 = auto).
     */
    private static void applyOverlayScale(Context ctx, View root) {
        if (root == null) return;
        float scale = computeScale(ctx);
        float density = ctx.getResources().getDisplayMetrics().density;

        View card = findView(root, "overlay_card");
        View divider = findView(root, "overlay_divider");
        TextView titleView = findView(root, "overlay_title");
        TextView messageView = findView(root, "overlay_message");
        TextView categoryView = findView(root, "overlay_category");
        ImageView closeBtn = findView(root, "overlay_close");

        int pad = dpToPx(density, 14f * scale);
        if (card != null) card.setPadding(pad, pad, pad, pad);
        if (categoryView != null) categoryView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f * scale);
        if (titleView != null) titleView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 17f * scale);
        if (messageView != null) messageView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14f * scale);
        if (divider != null) {
            android.view.ViewGroup.LayoutParams lp = divider.getLayoutParams();
            if (lp != null) {
                lp.height = Math.max(1, dpToPx(density, 1f * scale));
                divider.setLayoutParams(lp);
            }
        }
        if (closeBtn != null) {
            int size = dpToPx(density, 28f * scale);
            android.view.ViewGroup.LayoutParams lp = closeBtn.getLayoutParams();
            if (lp != null) {
                lp.width = size;
                lp.height = size;
                closeBtn.setLayoutParams(lp);
            }
        }
    }

    private static float computeScale(Context ctx) {
        int percent = getScalePercent(ctx);
        if (percent > 0) return Math.max(0.5f, Math.min(3.0f, percent / 100f));
        int widthPx = ctx.getResources().getDisplayMetrics().widthPixels;
        // 1920px wide car cluster -> 2.0x; 1080px phone -> 1.125x
        return Math.max(1.0f, Math.min(2.6f, widthPx / 960f));
    }

    private static int dpToPx(float density, float dp) {
        return Math.max(1, (int) (dp * density + 0.5f));
    }

    private void applyOverlayTheme(View root) {
        applyOverlayTheme(this, root);
    }

    private void showOverlay(String title, String message, String category, boolean preview,
                             boolean sticky) {
        if (!isEnabled(this) && !preview) {
            stopSelf();
            return;
        }
        if (windowManager == null) {
            stopSelf();
            return;
        }
        hideOverlay();

        int displayId = getDisplayId(this);
        int duration = sticky ? 0 : (preview ? 5 : getDuration(this));
        boolean activityAttempted = false;
        // Car head units may block TYPE_APPLICATION_OVERLAY on the HDMI cluster
        // display; Activity presentation via setLaunchDisplayId is the fallback.
        if (isActivityMode(this) && displayId >= 0
                && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            activityAttempted = true;
            if (launchActivityMode(displayId, title, message, category, duration)) {
                return;
            }
        }

        int layoutId = getResources().getIdentifier("notification_overlay", "layout", getPackageName());
        if (layoutId == 0) {
            stopSelf();
            return;
        }
        overlayView = LayoutInflater.from(this).inflate(layoutId, null);
        applyOverlayTheme(overlayView);

        TextView titleView = findView(overlayView, "overlay_title");
        TextView messageView = findView(overlayView, "overlay_message");
        TextView categoryView = findView(overlayView, "overlay_category");
        ImageView closeBtn = findView(overlayView, "overlay_close");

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
            closeBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { hideOverlay(); stopSelf(); }
            });
        }

        int type;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        } else {
            type = WindowManager.LayoutParams.TYPE_PHONE;
        }

        int w = getWidth(this);
        int h = getHeight(this);
        // Guard against stale/too-small saved dimensions on large car displays.
        android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
        int minW = Math.max(320, (int) (metrics.widthPixels * 0.28f));
        int minH = Math.max(120, (int) (metrics.heightPixels * 0.20f));
        if (w > 0) w = Math.max(minW, w);
        if (h > 0) h = Math.max(minH, h);
        params = new WindowManager.LayoutParams(
                w > 0 ? w : WindowManager.LayoutParams.WRAP_CONTENT,
                h > 0 ? h : WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                android.graphics.PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = getX(this);
        params.y = getY(this);
        params.packageName = getPackageName();

        // Key fix: WindowManager.LayoutParams.displayId is a hidden field and
        // getField() silently failed on the car ROM, so the overlay always landed
        // on the default display. Bind a WindowManager to the target Display via
        // Context.createDisplayContext() (public API 17+); that is how the
        // framework routes Presentation/secondary-display windows.
        WindowManager targetWm = windowManager;
        if (displayId >= 0) {
            try {
                android.hardware.display.DisplayManager dm =
                        (android.hardware.display.DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
                android.view.Display display = dm != null ? dm.getDisplay(displayId) : null;
                if (display == null) {
                    throw new IllegalStateException("Display " + displayId + " not found");
                }
                Context displayContext = createDisplayContext(display);
                targetWm = (WindowManager) displayContext.getSystemService(Context.WINDOW_SERVICE);
                boolean fieldSet = setDisplayIdField(params, displayId);
                android.util.Log.i(TAG, "Target displayId=" + displayId
                        + " name='" + display.getName() + "' flags=" + display.getFlags()
                        + " boundWindowManager=" + (targetWm != windowManager)
                        + " displayIdFieldSet=" + fieldSet);
            } catch (Throwable t) {
                android.util.Log.e(TAG, "Cannot bind display " + displayId + ": " + t.getMessage());
                String err = "无法绑定屏幕 " + displayId + "：" + t.getMessage();
                recordDisplayError(this, err);
                if (!activityAttempted && launchActivityMode(displayId, title, message, category, duration)) {
                    return;
                }
                android.widget.Toast.makeText(this, err + "（请勾选 Activity 模式）",
                        android.widget.Toast.LENGTH_LONG).show();
                overlayView = null;
                stopSelf();
                return;
            }
        }

        try {
            targetWm.addView(overlayView, params);
            activeWindowManager = targetWm;
            clearLastDisplayError(this);
            android.util.Log.i(TAG, "addView OK displayId=" + displayId
                    + " params=" + params.width + "x" + params.height
                    + " at (" + params.x + "," + params.y + ")");
        } catch (Exception e) {
            android.util.Log.e(TAG, "addView FAILED displayId=" + displayId
                    + " (" + e.getMessage() + ")");
            overlayView = null;
            // Never silently fall back to the main screen when the user picked
            // the cluster display; try Activity presentation on that display.
            if (displayId >= 0 && !activityAttempted
                    && launchActivityMode(displayId, title, message, category, duration)) {
                return;
            }
            if (displayId >= 0) {
                String err = "屏幕 " + displayId + " 投放失败：" + e.getMessage();
                recordDisplayError(this, err);
                android.widget.Toast.makeText(this, err + "（请勾选 Activity 模式）",
                        android.widget.Toast.LENGTH_LONG).show();
            }
            stopSelf();
            return;
        }

        if (duration > 0) {
            handler.postDelayed(new Runnable() {
                @Override public void run() { hideOverlay(); stopSelf(); }
            }, (long) duration * 1000L);
        }
    }

    private boolean launchActivityMode(int displayId, String title, String message,
                                       String category, int duration) {
        Intent act = new Intent(this, OverlayDisplayActivity.class);
        act.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        act.putExtra(OverlayDisplayActivity.EXTRA_TITLE, title);
        act.putExtra(OverlayDisplayActivity.EXTRA_MESSAGE, message);
        act.putExtra(OverlayDisplayActivity.EXTRA_CATEGORY, category);
        act.putExtra(OverlayDisplayActivity.EXTRA_DURATION, duration);
        act.putExtra(OverlayDisplayActivity.EXTRA_DISPLAY_ID, displayId);
        android.app.ActivityOptions options = android.app.ActivityOptions.makeBasic();
        options.setLaunchDisplayId(displayId);
        try {
            startActivity(act, options.toBundle());
            clearLastDisplayError(this);
            android.util.Log.i(TAG, "Activity mode launched on displayId=" + displayId);
            if (duration > 0) {
                handler.postDelayed(this::stopSelf, (long) duration * 1000L + 500L);
            }
            return true;
        } catch (Exception e) {
            String err = "Activity 模式投放屏幕 " + displayId + " 失败：" + e.getMessage();
            recordDisplayError(this, err);
            android.util.Log.e(TAG, err);
            return false;
        }
    }

    private void hideOverlay() {
        handler.removeCallbacksAndMessages(null);
        androidx.localbroadcastmanager.content.LocalBroadcastManager.getInstance(this)
                .sendBroadcast(new Intent(ACTION_HIDE_ACTIVITY));
        WindowManager wm = activeWindowManager != null ? activeWindowManager : windowManager;
        if (overlayView != null && wm != null) {
            try {
                wm.removeViewImmediate(overlayView);
            } catch (Exception ignored) {
            }
            overlayView = null;
            activeWindowManager = null;
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends View> T findView(View root, String name) {
        int id = root.getContext().getResources()
                .getIdentifier(name, "id", root.getContext().getPackageName());
        if (id == 0) return null;
        return (T) root.findViewById(id);
    }
}

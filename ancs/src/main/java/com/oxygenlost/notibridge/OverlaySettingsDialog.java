package com.oxygenlost.notibridge;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Point;
import android.view.Display;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.ArrayAdapter;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Overlay settings dialog, accessible without a Bluetooth connection.
 * Configure target display, X/Y position, width/height, auto-dismiss
 * duration, and preview the result in real time.
 */
public class OverlaySettingsDialog {
    private final Activity activity;

    public OverlaySettingsDialog(Activity activity) {
        this.activity = activity;
    }

    public void show() {
        ScrollView scroll = new ScrollView(activity);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = 32;
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        final CheckBox enabled = new CheckBox(activity);
        enabled.setText("启用悬浮通知 (Enable floating overlay)");
        enabled.setChecked(OverlayService.isEnabled(activity));
        enabled.setTextSize(19);
        enabled.setMinHeight(60);
        root.addView(enabled);

        // ---- Display selection (incl. HDMI / cluster presentation displays) ----
        root.addView(label(activity, "显示屏幕 (Display，含 HDMI / 仪表屏)"));
        final Spinner displaySpinner = new Spinner(activity);
        final java.util.List<String> displayOptions = new java.util.ArrayList<>();
        final java.util.List<Integer> displayIds = new java.util.ArrayList<>();
        displayOptions.add("默认屏幕 (Default)");
        displayIds.add(-1);

        android.hardware.display.DisplayManager dm =
                (android.hardware.display.DisplayManager) activity.getSystemService(Context.DISPLAY_SERVICE);
        int curDisplayId = OverlayService.getDisplayId(activity);
        int selectedIndex = 0;
        try {
            for (int id : getDisplayIds()) {
                Display d = dm.getDisplay(id);
                if (d == null) {
                    displayOptions.add("屏幕 " + id + " (未枚举，可手动指定)");
                    displayIds.add(id);
                    if (id == curDisplayId) selectedIndex = displayIds.size() - 1;
                    continue;
                }
                Point size = new Point();
                d.getSize(size);
                String name = d.getName();
                int flags = d.getFlags();
                StringBuilder desc = new StringBuilder()
                        .append("屏幕 ").append(id).append(" (").append(size.x).append("x").append(size.y).append(")");
                if (name != null && !name.isEmpty()) desc.append(" ").append(name);
                if ((flags & Display.FLAG_PRESENTATION) != 0) desc.append(" [PRESENTATION]");
                if ((flags & Display.FLAG_SECURE) != 0) desc.append(" [SECURE]");
                displayOptions.add(desc.toString());
                displayIds.add(id);
                if (id == curDisplayId) selectedIndex = displayIds.size() - 1;
            }
        } catch (Exception ignored) {
        }
        displaySpinner.setAdapter(new ArrayAdapter<>(activity,
                android.R.layout.simple_spinner_item, displayOptions));
        displaySpinner.setSelection(selectedIndex);
        root.addView(displaySpinner);

        final EditText displayIdInput = numberField(activity, String.valueOf(curDisplayId));
        displayIdInput.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        displaySpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int pos, long id) {
                if (pos >= 0 && pos < displayIds.size()) {
                    displayIdInput.setText(String.valueOf(displayIds.get(pos)));
                }
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });
        root.addView(label(activity, "手动显示 ID (-1 = 默认屏；可填仪表屏/HDMI 的 displayId)"));
        root.addView(displayIdInput);

        final CheckBox activityMode = new CheckBox(activity);
        activityMode.setText("仪表屏兼容投放 (Activity 模式，HDMI 不显示时勾选)");
        activityMode.setChecked(OverlayService.isActivityMode(activity));
        root.addView(activityMode);

        // ---- Position ----
        root.addView(label(activity,"位置 X / Y (像素，左上角为 0,0)"));
        LinearLayout posRow = row(activity);
        final EditText xInput = numberField(activity, String.valueOf(OverlayService.getX(activity)));
        final EditText yInput = numberField(activity, String.valueOf(OverlayService.getY(activity)));
        posRow.addView(fieldLabel(activity, "X:"));
        posRow.addView(xInput);
        posRow.addView(fieldLabel(activity, "  Y:"));
        posRow.addView(yInput);
        root.addView(posRow);

        // ---- Size ----
        root.addView(label(activity,"大小 宽 / 高 (像素，0 = 自适应内容；固定宽≥320、高≥120)"));
        LinearLayout sizeRow = row(activity);
        final EditText wInput = numberField(activity, String.valueOf(OverlayService.getWidth(activity)));
        final EditText hInput = numberField(activity, String.valueOf(OverlayService.getHeight(activity)));
        sizeRow.addView(fieldLabel(activity, "宽:"));
        sizeRow.addView(wInput);
        sizeRow.addView(fieldLabel(activity, "  高:"));
        sizeRow.addView(hInput);
        root.addView(sizeRow);

        // ---- Duration ----
        root.addView(label(activity,"显示时长 (秒，0 = 不自动消失)"));
        final EditText durInput = numberField(activity,
                String.valueOf(OverlayService.getDuration(activity)));
        // numberField uses width=0 + weight for horizontal rows; in the vertical
        // root that collapses to zero width, so force a full-width layout here.
        durInput.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(durInput);

        // ---- Inner card opacity ----
        root.addView(label(activity,"内部卡片透明度 (0-100%，100 = 完全不透明；外部已无半透明)"));
        final EditText opacityInput = numberField(activity,
                String.valueOf(OverlayService.getOpacity(activity)));
        opacityInput.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(opacityInput);

        // ---- Corner radius ----
        root.addView(label(activity,"卡片圆角半径 (dp，0 = 直角)"));
        LinearLayout radiusRow = row(activity);
        final EditText radiusInput = numberField(activity,
                String.valueOf(OverlayService.getCornerRadius(activity)));
        radiusRow.addView(fieldLabel(activity, "圆角:"));
        radiusRow.addView(radiusInput);
        root.addView(radiusRow);

        // ---- Bubble scale (auto by display width, or explicit %) ----
        root.addView(label(activity,"气泡整体缩放 (%，0 = 按屏幕宽度自动放大；1920宽屏约 200%)"));
        final EditText scaleInput = numberField(activity,
                String.valueOf(OverlayService.getScalePercent(activity)));
        scaleInput.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(scaleInput);

        String lastError = OverlayService.getLastDisplayError(activity);
        if (lastError != null && !lastError.isEmpty()) {
            root.addView(label(activity, "上次投放错误：" + lastError + "（可勾选上方 Activity 模式）"));
        }
        root.addView(label(activity,"提示：设置打开期间一直显示实时预览，关闭设置后自动消失；需「显示在其他应用上方」权限"));

        // Check overlay permission
        if (!android.provider.Settings.canDrawOverlays(activity)) {
            Button permBtn = new Button(activity);
            permBtn.setText("授予悬浮窗权限");
            permBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try {
                        activity.startActivity(new android.content.Intent(
                                android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                android.net.Uri.parse("package:" + activity.getPackageName())));
                    } catch (Exception e) {
                        Toast.makeText(activity, "请手动开启悬浮窗权限", Toast.LENGTH_SHORT).show();
                    }
                }
            });
            root.addView(permBtn);
        }

        // Live sticky preview: starts as soon as the settings dialog opens,
        // refreshes as any parameter changes, and stays until the dialog closes.
        final android.os.Handler previewHandler = new android.os.Handler(android.os.Looper.getMainLooper());
        final Runnable refreshPreview = () -> {
            OverlayService.setEnabled(activity, enabled.isChecked());
            OverlayService.setDisplayId(activity,
                    parseIntOrDefault(displayIdInput.getText().toString(), -1));
            OverlayService.setActivityMode(activity, activityMode.isChecked());
            OverlayService.setX(activity, parseIntOrDefault(xInput.getText().toString(), 40));
            OverlayService.setY(activity, parseIntOrDefault(yInput.getText().toString(), 60));
            OverlayService.setWidth(activity, parseIntOrDefault(wInput.getText().toString(), 0));
            OverlayService.setHeight(activity, parseIntOrDefault(hInput.getText().toString(), 0));
            OverlayService.setDuration(activity, parseIntOrDefault(durInput.getText().toString(), 10));
            OverlayService.setOpacity(activity, parseIntOrDefault(opacityInput.getText().toString(), 95));
            OverlayService.setCornerRadius(activity, parseIntOrDefault(radiusInput.getText().toString(), 16));
            OverlayService.setScalePercent(activity, parseIntOrDefault(scaleInput.getText().toString(), 0));
            OverlayService.showStickyPreview(activity);
        };
        final Runnable scheduleRefresh = () -> {
            previewHandler.removeCallbacks(refreshPreview);
            previewHandler.postDelayed(refreshPreview, 350);
        };
        watch(displayIdInput, scheduleRefresh);
        watch(xInput, scheduleRefresh);
        watch(yInput, scheduleRefresh);
        watch(wInput, scheduleRefresh);
        watch(hInput, scheduleRefresh);
        watch(durInput, scheduleRefresh);
        watch(opacityInput, scheduleRefresh);
        watch(radiusInput, scheduleRefresh);
        watch(scaleInput, scheduleRefresh);

        Button presetBtn = new Button(activity);
        presetBtn.setText("一键适配 12.3寸 1920×720 车机屏");
        presetBtn.setTextSize(17);
        presetBtn.setMinHeight(60);
        presetBtn.setOnClickListener(v -> {
            displayIdInput.setText("-1");
            xInput.setText("60");
            yInput.setText("40");
            wInput.setText("0");
            hInput.setText("0");
            scaleInput.setText("200");
            opacityInput.setText("95");
            radiusInput.setText("24");
            refreshPreview.run();
            Toast.makeText(activity, "已应用 1920×720 车机大屏预设", Toast.LENGTH_SHORT).show();
        });
        root.addView(presetBtn);
        activityMode.setOnCheckedChangeListener((buttonView, isChecked) -> scheduleRefresh.run());

        final boolean[] timedPreviewRequested = {false};
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("悬浮通知设置 · 实时预览 (Overlay Settings)")
                .setView(scroll)
                .setPositiveButton("保存", (d, which) -> {
                    refreshPreview.run();
                    Toast.makeText(activity, "已保存", Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton("预览 5 秒", (d, which) -> {
                    timedPreviewRequested[0] = true;
                    refreshPreview.run();
                    OverlayService.showPreview(activity);
                })
                .setNegativeButton("取消", null)
                .create();
        dialog.setOnDismissListener(d -> {
            previewHandler.removeCallbacks(refreshPreview);
            if (!timedPreviewRequested[0]) {
                OverlayService.hide(activity);
            }
        });
        dialog.show();
        CarUi.styleDialog(dialog);
        refreshPreview.run();
    }

    private int[] getDisplayIds() {
        // On Android 9 / car head units, the HDMI cluster may be a presentation
        // display not reported by SurfaceFlinger --display-id; enumerate both
        // DisplayManager.getDisplays() and SurfaceFlinger and merge the IDs.
        java.util.List<Integer> ids = new java.util.ArrayList<>();
        try {
            android.hardware.display.DisplayManager dm =
                    (android.hardware.display.DisplayManager) activity.getSystemService(Context.DISPLAY_SERVICE);
            if (dm != null) {
                for (Display d : dm.getDisplays()) {
                    if (d != null && !ids.contains(d.getDisplayId())) ids.add(d.getDisplayId());
                }
            }
        } catch (Exception ignored) {
        }
        try {
            Process p = Runtime.getRuntime().exec("dumpsys SurfaceFlinger --display-id");
            java.io.BufferedReader r = new java.io.BufferedReader(
                    new java.io.InputStreamReader(p.getInputStream()));
            String line;
            while ((line = r.readLine()) != null) {
                java.util.regex.Matcher m = java.util.regex.Pattern
                        .compile("Display\\s+(\\d+)").matcher(line);
                if (m.find()) {
                    int id = Integer.parseInt(m.group(1));
                    if (!ids.contains(id)) ids.add(id);
                }
            }
            r.close();
        } catch (Exception ignored) {
        }
        if (ids.isEmpty()) {
            ids.add(0);
            ids.add(1);
        }
        java.util.Collections.sort(ids);
        int[] out = new int[ids.size()];
        for (int i = 0; i < ids.size(); i++) out[i] = ids.get(i);
        return out;
    }

    private static TextView label(Context c, String text) {
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextSize(17);
        tv.setPadding(0, 22, 0, 8);
        tv.setTextColor(androidx.core.content.ContextCompat.getColor(c, R.color.dialog_label_text));
        return tv;
    }

    private static LinearLayout row(Context c) {
        LinearLayout ll = new LinearLayout(c);
        ll.setOrientation(LinearLayout.HORIZONTAL);
        ll.setGravity(android.view.Gravity.CENTER_VERTICAL);
        return ll;
    }

    private static TextView fieldLabel(Context c, String text) {
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextSize(18);
        return tv;
    }

    private static EditText numberField(Context c, String value) {
        EditText et = new EditText(c);
        et.setText(value);
        et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER |
                android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
        et.setMinWidth(180);
        et.setMinHeight(64);
        et.setTextSize(19);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        et.setLayoutParams(lp);
        return et;
    }

    private static void watch(EditText et, final Runnable onChange) {
        et.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(android.text.Editable e) { onChange.run(); }
        });
    }

    private static int parseIntOrDefault(String s, int def) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return def; }
    }
}

package com.oxygenlost.notibridge;

import android.app.AlertDialog;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;

/** Shared car head unit UI helpers: large, left-aligned, easy-to-tap controls. */
public final class CarUi {
    private CarUi() {
    }

    public static void styleDialog(AlertDialog dialog) {
        if (dialog == null) return;
        int[] ids = {android.R.id.button1, android.R.id.button2, android.R.id.button3};
        View buttonBar = null;
        for (int id : ids) {
            try {
                Button b = dialog.findViewById(id);
                if (b == null) continue;
                b.setTextSize(19);
                b.setMinHeight(64);
                b.setPadding(28, 12, 28, 12);
                b.setGravity(Gravity.CENTER);
                if (b.getParent() instanceof ViewGroup) {
                    buttonBar = (View) b.getParent();
                    if (b.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                        ((LinearLayout.LayoutParams) b.getLayoutParams()).gravity = Gravity.LEFT;
                    }
                }
            } catch (Exception ignored) {
            }
        }
        // Align the whole dialog button bar to the left edge of the dialog
        if (buttonBar instanceof LinearLayout) {
            LinearLayout bar = (LinearLayout) buttonBar;
            bar.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        }
    }
}

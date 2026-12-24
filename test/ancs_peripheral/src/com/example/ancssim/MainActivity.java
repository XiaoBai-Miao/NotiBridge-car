package com.example.ancssim;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Button;
import android.view.ViewGroup;

public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(40, 60, 40, 40);
        TextView tv = new TextView(this);
        tv.setText("ANCS Simulator (fake iPhone)\n\nTap Start, then open NotiBridge and connect to 'ANCS-Simulator'.\nA fake notification will appear.");
        tv.setTextSize(18);
        root.addView(tv);
        Button btn = new Button(this);
        btn.setText("Start ANCS Peripheral");
        btn.setOnClickListener(new android.view.View.OnClickListener() {
            @Override public void onClick(android.view.View v) {
                Intent i = new Intent(MainActivity.this, AncsPeripheralService.class);
                startForegroundService(i);
                btn.setText("Running - scanning for NotiBridge...");
            }
        });
        root.addView(btn);
        setContentView(root);
    }
}

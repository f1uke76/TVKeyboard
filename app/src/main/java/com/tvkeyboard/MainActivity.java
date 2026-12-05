package com.tvkeyboard;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.widget.Button;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.tvkeyboard.common.DebugLog;
import com.tvkeyboard.common.PanelPrefs;

/**
 * Settings screen for the QR panel: side, size and corner style.
 */
public class MainActivity extends AppCompatActivity {

    private static final int COLOR_ON = 0xFF5C6BC0;
    private static final int COLOR_OFF = 0xFF333350;

    private Button btnPosLeft;
    private Button btnPosRight;
    private Button btnStyleRound;
    private Button btnStyleSharp;
    private TextView tvSizeValue;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        DebugLog.init(this);
        setContentView(R.layout.activity_main);

        findViewById(R.id.tv_about).setOnClickListener(v -> {
            startActivity(new Intent(this, AboutActivity.class));
        });

        setupPanelControls();
    }

    private void setupPanelControls() {
        btnPosLeft = findViewById(R.id.btn_pos_left);
        btnPosRight = findViewById(R.id.btn_pos_right);
        btnStyleRound = findViewById(R.id.btn_style_round);
        btnStyleSharp = findViewById(R.id.btn_style_sharp);
        tvSizeValue = findViewById(R.id.tv_size_value);

        btnPosLeft.setOnClickListener(v -> applySide(true));
        btnPosRight.setOnClickListener(v -> applySide(false));
        btnStyleRound.setOnClickListener(v -> applyStyle(true));
        btnStyleSharp.setOnClickListener(v -> applyStyle(false));

        findViewById(R.id.btn_size_minus).setOnClickListener(v -> stepSize(-PanelPrefs.STEP_DP));
        findViewById(R.id.btn_size_plus).setOnClickListener(v -> stepSize(PanelPrefs.STEP_DP));

        refresh();
    }

    private void applySide(boolean left) {
        PanelPrefs.setLeft(this, left);
        DebugLog.i("panel side -> " + (left ? "left" : "right"));
        refresh();
    }

    private void applyStyle(boolean rounded) {
        PanelPrefs.setRounded(this, rounded);
        DebugLog.i("panel style -> " + (rounded ? "rounded" : "sharp"));
        refresh();
    }

    private void stepSize(int delta) {
        int next = PanelPrefs.clamp(PanelPrefs.getSizeDp(this) + delta);
        PanelPrefs.setSizeDp(this, next);
        DebugLog.i("panel size -> " + next + "dp");
        refresh();
    }

    private static void tint(Button button, boolean on) {
        button.setBackgroundTintList(ColorStateList.valueOf(on ? COLOR_ON : COLOR_OFF));
    }

    private void refresh() {
        boolean left = PanelPrefs.isLeft(this);
        boolean rounded = PanelPrefs.isRounded(this);
        int size = PanelPrefs.getSizeDp(this);

        tint(btnPosLeft, left);
        tint(btnPosRight, !left);
        tint(btnStyleRound, rounded);
        tint(btnStyleSharp, !rounded);
        tvSizeValue.setText(size + " dp");
    }
}

package com.tvkeyboard;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.tvkeyboard.common.DebugLog;
import com.tvkeyboard.common.PanelPrefs;
import com.tvkeyboard.phone.PhoneInputActivity;
import com.tvkeyboard.tv.TvInputActivity;

/**
 * Launch screen: pick TV or phone mode, and tune the QR panel.
 */
public class MainActivity extends AppCompatActivity {

    private static final int COLOR_ON = 0xFF5C6BC0;
    private static final int COLOR_OFF = 0xFF333350;

    private Button btnPosLeft;
    private Button btnPosRight;
    private TextView tvSizeValue;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        DebugLog.init(this);
        setContentView(R.layout.activity_main);

        findViewById(R.id.btn_tv_mode).setOnClickListener(v -> {
            startActivity(new Intent(this, TvInputActivity.class));
        });

        findViewById(R.id.btn_phone_mode).setOnClickListener(v -> {
            startActivity(new Intent(this, PhoneInputActivity.class));
        });

        findViewById(R.id.tv_about).setOnClickListener(v -> {
            startActivity(new Intent(this, AboutActivity.class));
        });

        setupPanelControls();
    }

    private void setupPanelControls() {
        btnPosLeft = findViewById(R.id.btn_pos_left);
        btnPosRight = findViewById(R.id.btn_pos_right);
        tvSizeValue = findViewById(R.id.tv_size_value);

        btnPosLeft.setOnClickListener(v -> applySide(true));
        btnPosRight.setOnClickListener(v -> applySide(false));

        findViewById(R.id.btn_size_minus).setOnClickListener(v -> stepSize(-PanelPrefs.STEP_DP));
        findViewById(R.id.btn_size_plus).setOnClickListener(v -> stepSize(PanelPrefs.STEP_DP));

        refresh();
    }

    private void applySide(boolean left) {
        PanelPrefs.setLeft(this, left);
        DebugLog.i("panel side -> " + (left ? "left" : "right"));
        refresh();
    }

    private void stepSize(int delta) {
        int next = PanelPrefs.clamp(PanelPrefs.getSizeDp(this) + delta);
        PanelPrefs.setSizeDp(this, next);
        DebugLog.i("panel size -> " + next + "dp");
        refresh();
    }

    private void refresh() {
        boolean left = PanelPrefs.isLeft(this);
        int size = PanelPrefs.getSizeDp(this);

        btnPosLeft.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(left ? COLOR_ON : COLOR_OFF));
        btnPosRight.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(left ? COLOR_OFF : COLOR_ON));
        tvSizeValue.setText(size + " dp");
    }
}

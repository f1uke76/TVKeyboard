package com.tvkeyboard;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.tvkeyboard.common.DebugLog;
import com.tvkeyboard.common.DebugState;

/** Hidden debug screen: state, last events, and the current connection URL. */
public class DebugActivity extends AppCompatActivity {

    private TextView tvState;
    private TextView tvLog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        DebugLog.init(this);
        setContentView(R.layout.activity_debug);

        tvState = findViewById(R.id.tv_state);
        tvLog = findViewById(R.id.tv_log);

        findViewById(R.id.btn_refresh).setOnClickListener(v -> refresh());
        findViewById(R.id.btn_copy).setOnClickListener(v -> copyUrl());
        findViewById(R.id.btn_clear).setOnClickListener(v -> {
            DebugLog.clear();
            refresh();
            toast("已清空");
        });

        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        String state = "输入法: " + (DebugState.imeVisible ? "显示" : "隐藏")
                + "\n已连接: " + DebugState.clients + " 台"
                + "\n地址: " + orEmpty(DebugState.url)
                + "\n令牌: " + orEmpty(DebugState.token)
                + "\n最后文本: " + orEmpty(DebugState.lastText)
                + "\n最后动作: " + orEmpty(DebugState.lastAction);
        tvState.setText(state);
        tvLog.setText(DebugLog.read());
    }

    private void copyUrl() {
        if (DebugState.url == null || DebugState.url.isEmpty()) {
            toast("暂无地址");
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("TVKeyboard", DebugState.url));
        toast("已复制");
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    private String orEmpty(String value) {
        return value == null || value.isEmpty() ? "-" : value;
    }
}

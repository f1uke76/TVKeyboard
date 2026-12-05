package com.tvkeyboard.common;

import android.content.Context;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Small local log for the hidden debug screen. Never used for normal UI text. */
public final class DebugLog {

    private static final String TAG = "TVKeyboard";
    private static final String FILE_NAME = "debug.log";
    private static final long MAX_BYTES = 256 * 1024L;
    private static final Object LOCK = new Object();
    private static Context appContext;

    private DebugLog() {}

    public static void init(Context context) {
        if (appContext == null && context != null) {
            appContext = context.getApplicationContext();
        }
    }

    public static void i(String message) {
        Log.i(TAG, message);
        append("I", message);
    }

    public static void e(String message) {
        Log.e(TAG, message);
        append("E", message);
    }

    private static void append(String level, String message) {
        if (appContext == null || message == null) return;
        synchronized (LOCK) {
            File file = new File(appContext.getFilesDir(), FILE_NAME);
            try {
                if (file.length() > MAX_BYTES) {
                    // Keep the file bounded; the debug screen only needs recent events.
                    file.delete();
                }
                String line = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(new Date())
                        + " " + level + " " + message + "\n";
                try (FileOutputStream out = new FileOutputStream(file, true)) {
                    out.write(line.getBytes(StandardCharsets.UTF_8));
                }
            } catch (Exception ignored) {
            }
        }
    }

    public static String read() {
        if (appContext == null) return "日志未初始化";
        synchronized (LOCK) {
            File file = new File(appContext.getFilesDir(), FILE_NAME);
            if (!file.exists()) return "暂无日志";
            try (FileInputStream in = new FileInputStream(file);
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096];
                int read;
                while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
                String text = new String(out.toByteArray(), StandardCharsets.UTF_8);
                return text.isEmpty() ? "暂无日志" : text;
            } catch (Exception e) {
                return "读取日志失败: " + e.getMessage();
            }
        }
    }

    public static void clear() {
        if (appContext == null) return;
        synchronized (LOCK) {
            File file = new File(appContext.getFilesDir(), FILE_NAME);
            if (file.exists()) file.delete();
        }
    }
}

package com.tvkeyboard.common;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * QR panel layout preferences: which side the card sits on, and how big it is.
 * Read by the IME on every show, written by the settings screen.
 */
public final class PanelPrefs {

    private static final String PREFS = "tvkb_panel";
    private static final String KEY_LEFT = "qr_left";
    private static final String KEY_SIZE_DP = "qr_size_dp";
    private static final String KEY_ROUNDED = "qr_rounded";

    public static final int DEFAULT_SIZE_DP = 112;
    public static final int MIN_SIZE_DP = 72;
    public static final int MAX_SIZE_DP = 200;
    public static final int STEP_DP = 8;

    private PanelPrefs() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** true = card hugs the left edge, false = right edge (default). */
    public static boolean isLeft(Context c) {
        return prefs(c).getBoolean(KEY_LEFT, false);
    }

    public static void setLeft(Context c, boolean left) {
        prefs(c).edit().putBoolean(KEY_LEFT, left).apply();
    }

    public static int getSizeDp(Context c) {
        int v = prefs(c).getInt(KEY_SIZE_DP, DEFAULT_SIZE_DP);
        return clamp(v);
    }

    public static void setSizeDp(Context c, int dp) {
        prefs(c).edit().putInt(KEY_SIZE_DP, clamp(dp)).apply();
    }

    /** true = rounded corners on the card and white plate, false = square. */
    public static boolean isRounded(Context c) {
        return prefs(c).getBoolean(KEY_ROUNDED, true);
    }

    public static void setRounded(Context c, boolean rounded) {
        prefs(c).edit().putBoolean(KEY_ROUNDED, rounded).apply();
    }

    public static int clamp(int dp) {
        if (dp < MIN_SIZE_DP) return MIN_SIZE_DP;
        if (dp > MAX_SIZE_DP) return MAX_SIZE_DP;
        return dp;
    }
}

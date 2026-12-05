package com.tvkeyboard.common;

/** In-memory state shown by the hidden debug screen. */
public final class DebugState {
    public static volatile String token = "";
    public static volatile String url = "";
    public static volatile String lastText = "";
    public static volatile String lastAction = "";
    public static volatile int clients = 0;
    public static volatile boolean imeVisible = false;

    private DebugState() {}
}

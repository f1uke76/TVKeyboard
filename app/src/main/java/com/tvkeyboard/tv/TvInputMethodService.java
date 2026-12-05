package com.tvkeyboard.tv;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.media.AudioManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.tvkeyboard.R;
import com.tvkeyboard.common.DebugLog;
import com.tvkeyboard.common.DebugState;
import com.tvkeyboard.common.NetworkUtils;
import com.tvkeyboard.common.PanelPrefs;
import com.tvkeyboard.common.QrCodeGenerator;
import com.tvkeyboard.common.TvHttpServer;
import com.tvkeyboard.common.TvWebSocketServer;
import com.tvkeyboard.common.TvServerManager;

/**
 * Minimal TV IME.
 *
 * The keyboard area is fully transparent. Only a small QR card is drawn, with
 * one status line: "扫码以输入" or "已连接". The card side (left/right) and the
 * QR size are read from PanelPrefs on every show.
 *
 * Text arrives from the phone browser. Composing text (pinyin before candidate
 * selection) is mirrored into the target field with setComposingText, then
 * finished with finishComposingText when the phone commits a candidate.
 */
public class TvInputMethodService extends InputMethodService implements TvWebSocketServer.Listener {

    private TvWebSocketServer wsServer;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ConfirmKeyEventTracker confirmKeyTracker = new ConfirmKeyEventTracker();

    private View inputView;
    private boolean panelVisible;
    private ImageView ivQrCode;
    private TextView tvClientStatus;

    private String currentText = "";
    private String committedText = "";
    private boolean composingActive = false;
    /** Action declared by the focused field (IME_ACTION_*), captured on start input. */
    private int currentImeAction = EditorInfo.IME_ACTION_UNSPECIFIED;

    /** Card margin around the QR plate, in dp. Must stay in sync with the layout. */
    private static final int PANEL_MARGIN_DP = 12;
    /** Fallback panel height before the view has been measured (dp). */
    private static final int PANEL_HEIGHT_DP = 168;

    /** Measured height of the panel, i.e. the exact IME window height. */
    private int panelHeightPx = 0;
    /** QR edge length in px, as currently rendered. */
    private int qrSizePx = 0;

    @Override
    public void onCreate() {
        super.onCreate();
        DebugLog.init(this);
        applyWindowTransparency();
        applyWindowSize();
    }

    /**
     * The IME window must not paint anything of its own: no background, no dim.
     * Runs again once the window really exists (onCreate usually sees it null).
     */
    private void applyWindowTransparency() {
        try {
            Window window = getWindow() == null ? null : getWindow().getWindow();
            if (window == null) return;
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setDimAmount(0f);
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        } catch (Exception e) {
            DebugLog.e("window transparency failed: " + e);
        }
    }

    /**
     * Size the window to exactly the measured panel height. Any leftover strip
     * between the window top and the panel would be painted by the framework
     * and shows up as a white line above the card.
     */
    private void applyWindowSize() {
        try {
            Window window = getWindow() == null ? null : getWindow().getWindow();
            if (window == null) return;
            int height = panelHeightPx > 0
                    ? panelHeightPx
                    : (int) (PANEL_HEIGHT_DP * getResources().getDisplayMetrics().density);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = height;
            window.setAttributes(lp);
            window.setLayout(lp.width, lp.height);
        } catch (Exception e) {
            DebugLog.e("applyWindowSize failed: " + e);
        }
    }

    @Override
    public void onWindowShown() {
        super.onWindowShown();
        applyWindowTransparency();
        clearAncestorBackgrounds();
        applyPanelConfig();
        DebugLog.i("IME window shown");
    }

    /**
     * The IME decor adds its own container views above the input view; those can
     * carry a theme background that leaks out as a bright strip. Only the
     * ancestors of our own panel are cleared, never the panel itself.
     */
    private void clearAncestorBackgrounds() {
        try {
            if (inputView == null) return;
            ViewParent parent = inputView.getParent();
            while (parent instanceof View) {
                View v = (View) parent;
                v.setBackground(null);
                parent = v.getParent();
            }
        } catch (Exception e) {
            DebugLog.e("clearAncestorBackgrounds failed: " + e);
        }
    }

    @Override
    public void onComputeInsets(InputMethodService.Insets outInsets) {
        super.onComputeInsets(outInsets);
        // Reserve exactly the panel height, never the whole screen.
        int panelPx = panelHeightPx > 0
                ? panelHeightPx
                : (int) (PANEL_HEIGHT_DP * getResources().getDisplayMetrics().density);
        int screenHeight = getResources().getDisplayMetrics().heightPixels;
        int top = Math.max(0, screenHeight - panelPx);
        outInsets.contentTopInsets = top;
        outInsets.visibleTopInsets = top;
    }

    private void startServers() {
        TvServerManager.register(this, this);
        wsServer = TvServerManager.getWebSocketServer();
        DebugState.token = TvServerManager.getToken();
        DebugState.url = NetworkUtils.buildQrContent(
                NetworkUtils.getLocalIpAddress(this), TvHttpServer.HTTP_PORT, DebugState.token);
        DebugLog.i("IME server token ready");
    }

    @Override
    public View onCreateInputView() {
        startServers();
        inputView = LayoutInflater.from(this).inflate(R.layout.ime_tv_panel, null);
        inputView.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        ivQrCode = inputView.findViewById(R.id.iv_qr_code);
        tvClientStatus = inputView.findViewById(R.id.tv_client_status);
        // Fresh views start from the layout defaults, so force a re-apply.
        qrSizePx = 0;

        applyPanelConfig();
        updateClientStatus();
        return inputView;
    }

    /**
     * Apply the user's panel preferences (side + QR size), then re-measure the
     * panel so the IME window can be sized to it exactly.
     */
    private void applyPanelConfig() {
        if (inputView == null) return;
        try {
            float density = getResources().getDisplayMetrics().density;
            boolean left = PanelPrefs.isLeft(this);
            int sizeDp = PanelPrefs.getSizeDp(this);

            View card = inputView.findViewById(R.id.left_column);
            boolean rounded = PanelPrefs.isRounded(this);
            if (card != null) {
                card.setBackgroundResource(rounded
                        ? R.drawable.ime_qr_card_bg
                        : R.drawable.ime_qr_card_bg_square);
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) card.getLayoutParams();
                int margin = (int) (PANEL_MARGIN_DP * density);
                lp.gravity = (left ? Gravity.START : Gravity.END) | Gravity.BOTTOM;
                lp.leftMargin = left ? margin : 0;
                lp.rightMargin = left ? 0 : margin;
                lp.topMargin = 0;
                lp.bottomMargin = margin;
                card.setLayoutParams(lp);
            }

            if (ivQrCode != null) {
                ivQrCode.setBackgroundResource(rounded
                        ? R.drawable.qr_plate_bg
                        : R.drawable.qr_plate_bg_square);
                ivQrCode.setClipToOutline(rounded);
                int sizePx = (int) (sizeDp * density);
                if (sizePx != qrSizePx) {
                    LinearLayout.LayoutParams qlp =
                            (LinearLayout.LayoutParams) ivQrCode.getLayoutParams();
                    qlp.width = sizePx;
                    qlp.height = sizePx;
                    ivQrCode.setLayoutParams(qlp);
                    qrSizePx = sizePx;
                    setupQrCode();
                }
            }

            DisplayMetrics dm = getResources().getDisplayMetrics();
            inputView.measure(
                    View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            int measured = inputView.getMeasuredHeight();
            if (measured > 0) panelHeightPx = measured;

            applyWindowTransparency();
            applyWindowSize();
            clearAncestorBackgrounds();

            String side = left ? "左" : "右";
            DebugLog.i("panel cfg side=" + side + " qr=" + sizeDp + "dp"
                    + " style=" + (rounded ? "rounded" : "sharp")
                    + " h=" + panelHeightPx + "px");
        } catch (Exception e) {
            DebugLog.e("applyPanelConfig failed: " + e);
        }
    }

    private void setupQrCode() {
        String token = TvServerManager.getToken();
        if (token == null || token.isEmpty()) {
            if (tvClientStatus != null) tvClientStatus.setText("服务未启动");
            return;
        }
        String ip = NetworkUtils.getLocalIpAddress(this);
        String url = NetworkUtils.buildQrContent(ip, TvHttpServer.HTTP_PORT, token);
        DebugState.token = token;
        DebugState.url = url;
        DebugLog.i("QR " + url);

        if (ivQrCode != null) {
            int sizePx = qrSizePx > 0
                    ? qrSizePx
                    : (int) (PanelPrefs.getSizeDp(this) * getResources().getDisplayMetrics().density);
            Bitmap bmp = QrCodeGenerator.generate(url, sizePx);
            if (bmp != null) ivQrCode.setImageBitmap(bmp);
        }
    }

    private void updateClientStatus() {
        if (tvClientStatus == null) return;
        int count = wsServer != null ? wsServer.getConnectedClientCount() : 0;
        DebugState.clients = count;
        if (count > 0) {
            tvClientStatus.setText(count == 1 ? "已连接" : "已连接 " + count + " 台");
            tvClientStatus.setTextColor(0xFF7BD88F);
        } else {
            tvClientStatus.setText("扫码以输入");
            tvClientStatus.setTextColor(0xFFE8E8F0);
        }
        DebugLog.i("status=" + tvClientStatus.getText() + " clients=" + count);
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        panelVisible = true;
        DebugState.imeVisible = true;
        if (info != null) {
            currentImeAction = info.actionId != 0
                    ? info.actionId
                    : (info.imeOptions & EditorInfo.IME_MASK_ACTION);
        }
        if (!restarting) {
            // Start from what the field already contains, so reopening the same
            // field does not duplicate or wipe existing text on the first edit.
            String existing = "";
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) {
                CharSequence before = ic.getTextBeforeCursor(500, 0);
                if (before != null) existing = before.toString();
            }
            currentText = existing;
            committedText = existing;
            composingActive = false;
            DebugState.lastText = existing;
            if (wsServer != null) wsServer.broadcastSync(existing, false, "tv");
        }
        applyPanelConfig();
        setupQrCode();
        updateClientStatus();
        DebugLog.i("IME shown restarting=" + restarting);
    }

    @Override
    public void onFinishInputView(boolean finishingInput) {
        panelVisible = false;
        DebugState.imeVisible = false;
        composingActive = false;
        super.onFinishInputView(finishingInput);
    }

    @Override
    public boolean onEvaluateInputViewShown() {
        return true;
    }

    @Override
    public boolean onShowInputRequested(int flags, boolean configChange) {
        return true;
    }

    // ── Remote control key interception ──────────────────────────────────────

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (ConfirmKeyEventTracker.isConfirmKey(keyCode)) {
            if (!panelVisible || inputView == null) {
                return confirmKeyTracker.shouldSuppressRapidPress();
            }
            confirmKeyTracker.onKeyDown(event.getRepeatCount());
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            showImePicker();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            requestHideSelf(0);
            return super.onKeyDown(keyCode, event);
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (ConfirmKeyEventTracker.isConfirmKey(keyCode)) {
            if (!panelVisible || inputView == null) {
                return confirmKeyTracker.shouldSuppressRapidPress();
            }
            if (confirmKeyTracker.onKeyUp(event.isCanceled())) confirmInput();
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    private void showImePicker() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.showInputMethodPicker();
    }

    // ── WebSocket.Listener callbacks ─────────────────────────────────────────

    @Override
    public void onClientConnected(String sessionId, String clientIp) {
        mainHandler.post(() -> {
            updateClientStatus();
            // A phone that connects after the panel opened still needs the
            // field's current value; otherwise its first edit would duplicate.
            if (wsServer != null) wsServer.broadcastSync(currentText, false, "tv");
            DebugLog.i("client connected " + clientIp);
        });
    }

    @Override
    public void onClientDisconnected(String sessionId, int remaining) {
        mainHandler.post(() -> {
            updateClientStatus();
            DebugLog.i("client disconnected remaining=" + remaining);
        });
    }

    @Override
    public void onTextReceived(String text, boolean composing, String sessionId) {
        mainHandler.post(() -> applyRemoteText(text, composing));
    }

    @Override
    public void onActionReceived(String action, String sessionId) {
        mainHandler.post(() -> {
            DebugState.lastAction = action;
            switch (action) {
                case "confirm":
                    confirmInput();
                    break;
                case "dismiss":
                    requestHideSelf(0);
                    break;
                case "back":
                    sendDownUpKeyEvents(KeyEvent.KEYCODE_BACK);
                    break;
                case "clear":
                    clearInput();
                    break;
                case "menu":
                    showImePicker();
                    break;
                case "volume_up":
                    adjustVolume(AudioManager.ADJUST_RAISE);
                    break;
                case "volume_down":
                    adjustVolume(AudioManager.ADJUST_LOWER);
                    break;
                default:
                    break;
            }
        });
    }

    /**
     * Mirror the phone's full input value into the focused field.
     *
     * committedText is the part already committed by us. While the phone is
     * composing pinyin, only the delta after committedText becomes a composing
     * region, so the field shows "already committed + pinyin" exactly once.
     */
    private void applyRemoteText(String text, boolean composing) {
        InputConnection ic = getCurrentInputConnection();
        String newText = text == null ? "" : text;
        currentText = newText;
        DebugState.lastText = newText;
        DebugLog.i("text composing=" + composing + " len=" + newText.length());

        if (ic == null) return;
        ic.beginBatchEdit();
        try {
            if (newText.startsWith(committedText)) {
                String delta = newText.substring(committedText.length());
                if (composing) {
                    ic.setComposingText(delta, 1);
                    composingActive = true;
                } else {
                    if (composingActive) {
                        ic.setComposingText(delta, 1);
                        ic.finishComposingText();
                        composingActive = false;
                    } else if (!delta.isEmpty()) {
                        ic.commitText(delta, 1);
                    }
                    committedText = newText;
                }
            } else {
                // The phone edited text that was already committed (delete/select-all).
                if (composingActive) {
                    ic.setComposingText("", 1);
                    ic.finishComposingText();
                    composingActive = false;
                }
                if (!committedText.isEmpty()) {
                    ic.deleteSurroundingText(committedText.length(), 0);
                }
                if (composing) {
                    ic.setComposingText(newText, 1);
                    composingActive = true;
                    committedText = "";
                } else {
                    if (!newText.isEmpty()) ic.commitText(newText, 1);
                    committedText = newText;
                }
            }
        } catch (Exception e) {
            DebugLog.e("apply text failed: " + e);
        } finally {
            ic.endBatchEdit();
        }
    }

    private void confirmInput() {
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) {
            try {
                ic.finishComposingText();
            } catch (Exception ignored) {}
        }
        composingActive = false;
        DebugState.lastAction = "confirm";

        int action = currentImeAction;
        // NEXT/PREVIOUS just move focus (e.g. the WiFi password box jumps to the
        // "show password" checkbox). The phone's Send button means "confirm", so
        // downgrade navigation actions to DONE.
        if (action == EditorInfo.IME_ACTION_NEXT
                || action == EditorInfo.IME_ACTION_PREVIOUS
                || action == EditorInfo.IME_ACTION_UNSPECIFIED
                || action == EditorInfo.IME_ACTION_NONE) {
            action = EditorInfo.IME_ACTION_DONE;
        }

        boolean performed = false;
        if (ic != null) {
            try {
                performed = ic.performEditorAction(action);
            } catch (Exception e) {
                DebugLog.e("performEditorAction failed: " + e);
            }
        }
        if (!performed) {
            // Fallback for fields that ignore editor actions.
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
            DebugLog.i("confirm -> ENTER fallback");
        } else {
            DebugLog.i("confirm -> action=" + action + " declared=" + currentImeAction);
        }

        if (wsServer != null) wsServer.broadcastAction("confirmed");
        requestHideSelf(0);
    }

    private void clearInput() {
        InputConnection ic = getCurrentInputConnection();
        if (ic != null && !committedText.isEmpty()) {
            try {
                ic.deleteSurroundingText(committedText.length(), 0);
            } catch (Exception e) {
                DebugLog.e("clear failed: " + e);
            }
        }
        currentText = "";
        committedText = "";
        composingActive = false;
        DebugState.lastText = "";
    }

    private void adjustVolume(int direction) {
        AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (audio != null) audio.adjustVolume(direction, AudioManager.FLAG_SHOW_UI);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        DebugState.imeVisible = false;
        TvServerManager.unregister(this);
    }
}

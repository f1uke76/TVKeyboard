package com.tvkeyboard.tv;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.media.AudioManager;
import android.widget.ImageView;
import android.widget.TextView;

import com.tvkeyboard.R;
import com.tvkeyboard.common.DebugLog;
import com.tvkeyboard.common.DebugState;
import com.tvkeyboard.common.NetworkUtils;
import com.tvkeyboard.common.QrCodeGenerator;
import com.tvkeyboard.common.TvHttpServer;
import com.tvkeyboard.common.TvWebSocketServer;
import com.tvkeyboard.common.TvServerManager;

/**
 * Minimal TV IME.
 *
 * The keyboard area is fully transparent. Only a small QR card at the bottom-left
 * is drawn, with one status line: "扫码以输入" or "已连接".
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

    private static final int PANEL_HEIGHT_DP = 168;

    @Override
    public void onCreate() {
        super.onCreate();
        DebugLog.init(this);
        try {
            Window window = getWindow() == null ? null : getWindow().getWindow();
            if (window != null) {
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                window.setDimAmount(0f);
            }
        } catch (Exception e) {
            DebugLog.e("IME window setup failed: " + e);
        }
        applyWindowSize();
    }

    private void applyWindowSize() {
        try {
            Window window = getWindow() == null ? null : getWindow().getWindow();
            if (window == null) return;
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = (int) (PANEL_HEIGHT_DP * getResources().getDisplayMetrics().density);
            window.setAttributes(lp);
            window.setLayout(lp.width, lp.height);
        } catch (Exception e) {
            DebugLog.e("applyWindowSize failed: " + e);
        }
    }

    @Override
    public void onWindowShown() {
        super.onWindowShown();
        applyWindowSize();
        DebugLog.i("IME window shown");
    }

    @Override
    public void onComputeInsets(InputMethodService.Insets outInsets) {
        super.onComputeInsets(outInsets);
        // Reserve only a normal keyboard strip, never the whole screen.
        int panelPx = (int) (PANEL_HEIGHT_DP * getResources().getDisplayMetrics().density);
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
        final View leftColumn = inputView.findViewById(R.id.left_column);

        inputView.post(() -> {
            int[] location = new int[2];
            leftColumn.getLocationOnScreen(location);
            DebugLog.i("panel=" + inputView.getWidth() + "x" + inputView.getHeight()
                    + " qr=" + ivQrCode.getWidth() + "x" + ivQrCode.getHeight()
                    + " leftAt=" + location[0] + "," + location[1]);
        });

        setupQrCode();
        updateClientStatus();
        return inputView;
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
            int sizePx = (int) (112 * getResources().getDisplayMetrics().density);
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
        sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
        if (wsServer != null) wsServer.broadcastAction("confirmed");
        DebugLog.i("confirm -> ENTER");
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

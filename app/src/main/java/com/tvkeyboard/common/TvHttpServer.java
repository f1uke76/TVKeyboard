package com.tvkeyboard.common;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lightweight HTTP server that serves the web-based input page.
 * Phone users scan QR code -> browser opens -> type text -> synced to TV via WebSocket.
 */
public class TvHttpServer {

    public static final int HTTP_PORT = 8766;
    private static final String TAG = "TvHttpServer";

    private ServerSocket serverSocket;
    private final ExecutorService executor = Executors.newFixedThreadPool(8);
    private volatile boolean running = false;
    private final int wsPort;
    private final String authToken;
    private final Context context;

    public TvHttpServer(Context context, int wsPort, String authToken) {
        this.context = context.getApplicationContext();
        this.wsPort = wsPort;
        this.authToken = authToken;
    }

    public void start() throws IOException {
        serverSocket = new ServerSocket();
        serverSocket.setReuseAddress(true);
        serverSocket.bind(new InetSocketAddress(HTTP_PORT));
        running = true;
        executor.execute(() -> {
            while (running) {
                try {
                    Socket client = serverSocket.accept();
                    client.setSoTimeout(5000);
                    executor.execute(() -> handleClient(client));
                } catch (IOException e) {
                    if (running) Log.e(TAG, "Accept error", e);
                }
            }
        });
        Log.i(TAG, "HTTP server started on port " + HTTP_PORT);
    }

    public void stop() {
        running = false;
        try {
            if (serverSocket != null) serverSocket.close();
        } catch (IOException e) {
            e.printStackTrace();
        }
        executor.shutdownNow();
    }

    private void handleClient(Socket client) {
        try {
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(client.getInputStream()));
            String requestLine = reader.readLine();
            if (requestLine == null) return;

            if (authToken != null && !authToken.isEmpty()) {
                String[] requestParts = requestLine.split(" ");
                String target = requestParts.length > 1 ? requestParts[1] : "";
                int query = target.indexOf('?');
                String supplied = "";
                if (query >= 0) {
                    for (String item : target.substring(query + 1).split("&")) {
                        if (item.startsWith("token=")) supplied = item.substring(6);
                    }
                }
                if (!authToken.equals(supplied)) {
                    byte[] body = "Unauthorized".getBytes(StandardCharsets.UTF_8);
                    String response = "HTTP/1.1 401 Unauthorized\r\nContent-Length: " + body.length + "\r\nConnection: close\r\n\r\n";
                    OutputStream out = client.getOutputStream();
                    out.write(response.getBytes(StandardCharsets.UTF_8));
                    out.write(body);
                    out.flush();
                    return;
                }
            }

            // Read and discard headers
            String line;
            while ((line = reader.readLine()) != null && !line.isEmpty()) {}

            String html = buildHtmlPage(wsPort, authToken);
            byte[] body = html.getBytes(StandardCharsets.UTF_8);

            String response = "HTTP/1.1 200 OK\r\n"
                    + "Content-Type: text/html; charset=UTF-8\r\n"
                    + "Content-Length: " + body.length + "\r\n"
                    + "Cache-Control: no-store\r\n"
                    + "Connection: close\r\n"
                    + "\r\n";

            OutputStream out = client.getOutputStream();
            out.write(response.getBytes(StandardCharsets.UTF_8));
            out.write(body);
            out.flush();
        } catch (Exception e) {
            Log.e(TAG, "Handle client error", e);
        } finally {
            try { client.close(); } catch (IOException ignored) {}
        }
    }

    /**
     * Load the single-input page from assets and inject the per-session values.
     * Keeping the page in a real file makes the phone UI editable without touching Java.
     */
    private String buildHtmlPage(int wsPort, String authToken) {
        try (InputStream in = context.getAssets().open("input.html");
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
            String html = new String(out.toByteArray(), StandardCharsets.UTF_8);
            return html.replace("{{WS_PORT}}", String.valueOf(wsPort))
                    .replace("{{TOKEN}}", authToken == null ? "" : authToken);
        } catch (IOException e) {
            Log.e(TAG, "input.html missing", e);
            return "<!DOCTYPE html><html lang=\"zh\"><meta charset=\"utf-8\">"
                    + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                    + "<body style=\"background:#0b0b12;color:#fff;font-family:sans-serif;padding:24px\">"
                    + "网页资源缺失，请重新安装应用。</body></html>";
        }
    }
}

package com.bravetv.apple;

import android.content.Context;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.util.Log;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lightweight embedded HTTP server running inside Brave TV on port 3849.
 * Lets any iPhone (Safari / Home Screen PWA), Android phone, or Laptop on the
 * same Wi-Fi control Brave TV with zero app installation required.
 */
public class TvRemoteServer {
    public static final int PORT = 3849;
    private static final String TAG = "BraveRemoteServer";

    public interface Listener {
        String getStatusJson();
        void onRemoteKey(String key);
        void onRemoteCursorMove(float dx, float dy);
        void onRemoteTap();
        void onRemoteScroll(int dy);
        void onRemoteOpenUrl(String urlOrQuery, boolean newTab);
        void onRemoteText(String text);
        void onRemoteAction(String action);
        void onRemoteVideo(String cmd);
        void onRemoteSeek(float seconds);
        void onRemoteVolume(String cmd);
        void onRemoteZoom(int percent);
        void onRemoteCinema();
        void onRemoteApp(String target);
        void onRemoteUpdateAdblock();
        void onRemoteToggleShield();
        void onRemoteViewMode(String mode);
        void onRemoteFreeRam();
        void onRemoteTab(String cmd, int index);
        void onRemoteShred();
        void onRemotePin(String cmd, String url, String title);
        void onRemoteSleep(int minutes);
    }

    private final Context context;
    private final Listener listener;
    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private ServerSocket serverSocket;
    private volatile boolean running = false;
    private volatile long lastClientActivityMs = 0L;
    private byte[] cachedRemoteHtml;
    private byte[] cachedIconPng;

    public TvRemoteServer(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        this.cachedRemoteHtml = readAssetBytes("remote.html");
        this.cachedIconPng = readAssetBytes("brave_lion.png");
    }

    public void start() {
        if (running) return;
        running = true;
        new Thread(() -> {
            try {
                serverSocket = new ServerSocket(PORT);
                serverSocket.setReuseAddress(true);
                while (running) {
                    Socket client = serverSocket.accept();
                    try { client.setTcpNoDelay(true); } catch (Exception ignored) {}
                    pool.execute(() -> handleClient(client));
                }
            } catch (Exception e) {
                if (running) Log.e(TAG, "Server error", e);
            }
        }, "BraveRemoteServer").start();
    }

    public void stop() {
        running = false;
        try {
            if (serverSocket != null) serverSocket.close();
        } catch (Exception ignored) {}
        pool.shutdownNow();
    }

    public boolean isRemoteRecentlyActive() {
        return (System.currentTimeMillis() - lastClientActivityMs) < 15_000L;
    }

    public String getLocalIpAddress() {
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces != null && ifaces.hasMoreElements()) {
                NetworkInterface iface = ifaces.nextElement();
                if (!iface.isUp() || iface.isLoopback()) continue;
                Enumeration<InetAddress> addrs = iface.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                        return addr.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {}
        return "192.168.100.4";
    }

    private void handleClient(Socket socket) {
        try (Socket s = socket;
             BufferedInputStream in = new BufferedInputStream(s.getInputStream());
             BufferedOutputStream out = new BufferedOutputStream(s.getOutputStream())) {

            s.setSoTimeout(4000);
            String requestLine = readLine(in);
            if (requestLine == null || requestLine.isEmpty()) return;

            String[] parts = requestLine.split(" ");
            if (parts.length < 2) return;
            String method = parts[0];
            String fullPath = parts[1];

            int contentLength = 0;
            String headerLine;
            while ((headerLine = readLine(in)) != null && !headerLine.isEmpty()) {
                String lower = headerLine.toLowerCase();
                if (lower.startsWith("content-length:")) {
                    try {
                        contentLength = Integer.parseInt(headerLine.substring(15).trim());
                    } catch (Exception ignored) {}
                }
            }

            String body = "";
            if ("POST".equalsIgnoreCase(method) && contentLength > 0 && contentLength < 65536) {
                byte[] buf = new byte[contentLength];
                int readTotal = 0;
                while (readTotal < contentLength) {
                    int n = in.read(buf, readTotal, contentLength - readTotal);
                    if (n <= 0) break;
                    readTotal += n;
                }
                body = new String(buf, 0, readTotal, StandardCharsets.UTF_8);
            }

            String path = fullPath;
            String query = "";
            int qIdx = fullPath.indexOf('?');
            if (qIdx >= 0) {
                path = fullPath.substring(0, qIdx);
                query = fullPath.substring(qIdx + 1);
            }

            if ("/".equals(path) || "/index.html".equals(path)) {
                sendResponse(out, "200 OK", "text/html; charset=utf-8", cachedRemoteHtml);
                return;
            }
            if ("/icon.png".equals(path)) {
                sendResponse(out, "200 OK", "image/png", cachedIconPng);
                return;
            }
            if ("/api/status".equals(path)) {
                lastClientActivityMs = System.currentTimeMillis();
                String json = listener.getStatusJson();
                sendResponse(out, "200 OK", "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
                return;
            }
            lastClientActivityMs = System.currentTimeMillis();

            Map<String, String> params = parseForm(!body.isEmpty() ? body : query);

            if ("/api/key".equals(path)) {
                listener.onRemoteKey(params.getOrDefault("k", ""));
            } else if ("/api/cursor".equals(path)) {
                float dx = parseFloat(params.get("dx"), 0f);
                float dy = parseFloat(params.get("dy"), 0f);
                listener.onRemoteCursorMove(dx, dy);
            } else if ("/api/tap".equals(path)) {
                listener.onRemoteTap();
            } else if ("/api/scroll".equals(path)) {
                int dy = Math.round(parseFloat(params.get("dy"), 0f));
                listener.onRemoteScroll(dy);
            } else if ("/api/open".equals(path)) {
                boolean newTab = "1".equals(params.get("newTab")) || "true".equals(params.get("newTab"));
                listener.onRemoteOpenUrl(params.getOrDefault("u", ""), newTab);
            } else if ("/api/text".equals(path)) {
                listener.onRemoteText(params.getOrDefault("t", ""));
            } else if ("/api/action".equals(path)) {
                listener.onRemoteAction(params.getOrDefault("a", ""));
            } else if ("/api/video".equals(path)) {
                listener.onRemoteVideo(params.getOrDefault("c", ""));
            } else if ("/api/seek".equals(path)) {
                listener.onRemoteSeek(parseFloat(params.get("s"), 0f));
            } else if ("/api/volume".equals(path)) {
                listener.onRemoteVolume(params.getOrDefault("c", ""));
            } else if ("/api/zoom".equals(path)) {
                listener.onRemoteZoom(Math.round(parseFloat(params.get("z"), 100f)));
            } else if ("/api/cinema".equals(path)) {
                listener.onRemoteCinema();
            } else if ("/api/app".equals(path)) {
                listener.onRemoteApp(params.getOrDefault("t", ""));
            } else if ("/api/update-adblock".equals(path)) {
                listener.onRemoteUpdateAdblock();
            } else if ("/api/shield".equals(path)) {
                listener.onRemoteToggleShield();
            } else if ("/api/viewmode".equals(path)) {
                listener.onRemoteViewMode(params.getOrDefault("m", "auto"));
            } else if ("/api/freeram".equals(path)) {
                listener.onRemoteFreeRam();
            } else if ("/api/tab".equals(path)) {
                int idx = Math.round(parseFloat(params.get("i"), -1f));
                listener.onRemoteTab(params.getOrDefault("c", ""), idx);
            } else if ("/api/shred".equals(path)) {
                listener.onRemoteShred();
            } else if ("/api/pin".equals(path)) {
                listener.onRemotePin(params.getOrDefault("c", "add"), params.getOrDefault("u", ""), params.getOrDefault("t", ""));
            } else if ("/api/sleep".equals(path)) {
                int mins = Math.round(parseFloat(params.get("m"), 0f));
                listener.onRemoteSleep(mins);
            } else {
                sendResponse(out, "404 Not Found", "text/plain", "Not Found".getBytes(StandardCharsets.UTF_8));
                return;
            }

            sendResponse(out, "200 OK", "application/json", "{\"ok\":true}".getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {}
    }

    private void sendResponse(BufferedOutputStream out, String status, String contentType, byte[] data) throws Exception {
        if (data == null) data = new byte[0];
        String headers = "HTTP/1.1 " + status + "\r\n"
            + "Content-Type: " + contentType + "\r\n"
            + "Content-Length: " + data.length + "\r\n"
            + "Access-Control-Allow-Origin: *\r\n"
            + "Cache-Control: no-cache\r\n"
            + "Connection: close\r\n\r\n";
        out.write(headers.getBytes(StandardCharsets.UTF_8));
        out.write(data);
        out.flush();
    }

    private String readLine(InputStream in) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\n') break;
            if (b != '\r') baos.write(b);
        }
        if (b == -1 && baos.size() == 0) return null;
        return baos.toString("UTF-8");
    }

    private Map<String, String> parseForm(String raw) {
        Map<String, String> map = new HashMap<>();
        if (raw == null || raw.isEmpty()) return map;
        String[] pairs = raw.split("&");
        for (String pair : pairs) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                try {
                    String k = URLDecoder.decode(pair.substring(0, eq), "UTF-8");
                    String v = URLDecoder.decode(pair.substring(eq + 1), "UTF-8");
                    map.put(k, v);
                } catch (Exception ignored) {}
            }
        }
        return map;
    }

    private float parseFloat(String s, float fallback) {
        if (s == null) return fallback;
        try { return Float.parseFloat(s); } catch (Exception e) { return fallback; }
    }

    private byte[] readAssetBytes(String name) {
        try (InputStream is = context.getAssets().open(name);
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) > 0) baos.write(buf, 0, n);
            return baos.toByteArray();
        } catch (Exception e) {
            return new byte[0];
        }
    }
}

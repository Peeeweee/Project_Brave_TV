package com.bravetv.apple;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Persistent storage for Custom Pinned Top Sites & Recently Visited Pages (Resume Strip).
 */
public class BookmarksStore {
    private static final String PREFS = "bravetv_store";
    private static final String KEY_PINS = "custom_pins";
    private static final String KEY_HISTORY = "recent_history";
    private static final String KEY_ZOOM_PREFIX = "zoom_host_";
    private static final String KEY_VIEWMODE_PREFIX = "viewmode_host_";
    private static final String KEY_AGGRESSIVE_SHIELD = "aggressive_shield";
    private static final int MAX_PINS = 8;
    private static final int MAX_HISTORY = 5;

    public String getViewModeForUrl(String url) {
        String host = extractHost(url);
        if (host == null || host.isEmpty()) return "auto";
        return prefs.getString(KEY_VIEWMODE_PREFIX + host, "auto");
    }

    public void setViewModeForUrl(String url, String mode) {
        String host = extractHost(url);
        if (host == null || host.isEmpty()) return;
        prefs.edit().putString(KEY_VIEWMODE_PREFIX + host, mode).apply();
    }

    public boolean isAggressiveShield() {
        return prefs.getBoolean(KEY_AGGRESSIVE_SHIELD, true);
    }

    public void setAggressiveShield(boolean on) {
        prefs.edit().putBoolean(KEY_AGGRESSIVE_SHIELD, on).apply();
    }

    public int getZoomForUrl(String url, int defaultZoomPercent) {
        String host = extractHost(url);
        if (host == null || host.isEmpty()) return defaultZoomPercent;
        return prefs.getInt(KEY_ZOOM_PREFIX + host, defaultZoomPercent);
    }

    public void setZoomForUrl(String url, int zoomPercent) {
        String host = extractHost(url);
        if (host == null || host.isEmpty()) return;
        prefs.edit().putInt(KEY_ZOOM_PREFIX + host, zoomPercent).apply();
    }

    private final SharedPreferences prefs;

    public BookmarksStore(Context context) {
        this.prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        ensureDefaultPins();
    }

    private void ensureDefaultPins() {
        if (prefs.contains(KEY_PINS)) return;
        try {
            JSONArray arr = new JSONArray();
            arr.put(makePin("Spotify", "https://open.spotify.com", "spotify"));
            arr.put(makePin("YouTube", "https://www.youtube.com/tv", "youtube"));
            arr.put(makePin("Crunchyroll", "https://www.crunchyroll.com", "crunchyroll"));
            arr.put(makePin("Google", "https://www.google.com", "google"));
            prefs.edit().putString(KEY_PINS, arr.toString()).apply();
        } catch (Exception ignored) {}
    }

    private JSONObject makePin(String title, String url, String icon) throws Exception {
        JSONObject obj = new JSONObject();
        obj.put("title", title);
        obj.put("url", url);
        obj.put("icon", icon);
        return obj;
    }

    public String getPinsJson() {
        return prefs.getString(KEY_PINS, "[]");
    }

    public boolean addPin(String title, String url) {
        if (url == null || url.trim().isEmpty() || url.startsWith("file://")) return false;
        try {
            JSONArray arr = new JSONArray(getPinsJson());
            for (int i = 0; i < arr.length(); i++) {
                if (url.equalsIgnoreCase(arr.getJSONObject(i).optString("url"))) {
                    return true; // Already pinned
                }
            }
            if (arr.length() >= MAX_PINS) {
                // Keep within TV grid budget by replacing last non-core pin
                arr.remove(arr.length() - 1);
            }
            String cleanTitle = cleanTitle(title, url);
            arr.put(makePin(cleanTitle, url, detectIcon(url)));
            prefs.edit().putString(KEY_PINS, arr.toString()).apply();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public void removePin(String url) {
        if (url == null) return;
        try {
            JSONArray arr = new JSONArray(getPinsJson());
            JSONArray next = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                if (!url.equalsIgnoreCase(o.optString("url"))) {
                    next.put(o);
                }
            }
            prefs.edit().putString(KEY_PINS, next.toString()).apply();
        } catch (Exception ignored) {}
    }

    public String getHistoryJson() {
        return prefs.getString(KEY_HISTORY, "[]");
    }

    public void recordVisit(String title, String url) {
        if (url == null || url.isEmpty() || url.startsWith("file://") || url.equals("about:blank")) return;
        try {
            JSONArray arr = new JSONArray(getHistoryJson());
            JSONArray next = new JSONArray();

            JSONObject entry = new JSONObject();
            entry.put("title", cleanTitle(title, url));
            entry.put("url", url);
            entry.put("host", extractHost(url));
            next.put(entry);

            for (int i = 0; i < arr.length() && next.length() < MAX_HISTORY; i++) {
                JSONObject existing = arr.getJSONObject(i);
                if (!url.equalsIgnoreCase(existing.optString("url"))) {
                    next.put(existing);
                }
            }
            prefs.edit().putString(KEY_HISTORY, next.toString()).apply();
        } catch (Exception ignored) {}
    }

    private String cleanTitle(String title, String url) {
        if (title != null && !title.trim().isEmpty() && !title.startsWith("http")) {
            String t = title.trim();
            return t.length() > 28 ? t.substring(0, 26) + "…" : t;
        }
        String host = extractHost(url);
        if (host.startsWith("www.")) host = host.substring(4);
        int dot = host.indexOf('.');
        String base = dot > 0 ? host.substring(0, dot) : host;
        if (base.isEmpty()) return "Site";
        return Character.toUpperCase(base.charAt(0)) + base.substring(1);
    }

    private String extractHost(String url) {
        try {
            String h = Uri.parse(url).getHost();
            return h != null ? h : url;
        } catch (Exception e) {
            return url;
        }
    }

    private String detectIcon(String url) {
        String l = url.toLowerCase();
        if (l.contains("spotify")) return "spotify";
        if (l.contains("youtube")) return "youtube";
        if (l.contains("crunchyroll")) return "crunchyroll";
        if (l.contains("google.")) return "google";
        return "generic";
    }
}

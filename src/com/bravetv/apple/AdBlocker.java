package com.bravetv.apple;

import android.content.Context;
import android.net.Uri;
import android.webkit.WebResourceResponse;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Heavy-duty, O(1) network & cosmetic Ad/Popunder Blocker.
 * Loads 42,000+ domains from assets/adhosts.txt (sourced from anudeepND/blacklist)
 * asynchronously at startup with zero UI lag.
 */
public class AdBlocker {
    private static final AtomicInteger blockedCount = new AtomicInteger(0);
    private static final AtomicBoolean initialized = new AtomicBoolean(false);
    private static final Set<String> BLOCKED_DOMAINS = ConcurrentHashMap.newKeySet(48000);

    static {
        // Core streaming popunder & ad domains available immediately before async load completes
        BLOCKED_DOMAINS.addAll(Arrays.asList(
            "doubleclick.net", "googlesyndication.com", "googleadservices.com",
            "adservice.google.com", "pagead2.googlesyndication.com", "googleads.g.doubleclick.net",
            "google-analytics.com", "googletagmanager.com", "adnxs.com", "adsrvr.org",
            "amazon-adsystem.com", "criteo.com", "outbrain.com", "taboola.com",
            "popads.net", "popcash.net", "propellerads.com", "exoclick.com", "juicyads.com",
            "trafficjunky.net", "imasdk.googleapis.com", "fwmrm.net", "v.fwmrm.net",
            "adsterra.com", "highrevenuegate.com", "profitablegate.com", "monetag.com",
            "hilltopads.net", "clickadu.com", "onclickalgo.com", "onclickmax.com",
            "acscdn.com", "a-ads.com", "exosrv.com", "realsrv.com", "tsyndicate.com",
            "magsrv.com", "bidgear.com", "adskeeper.com", "mgid.com", "dtscout.com",
            "mc.yandex.ru", "histats.com", "adspyglass.com", "betterbanners.org",
            "alwingulla.com", "glizauvo.net", "inpagepush.com", "pushame.com",
            "pushub.net", "syndication.realsrv.com"
        ));
    }

    private static final String[] BLOCKED_URL_FRAGMENTS = new String[] {
        "/pagead/", "/api/stats/ads", "/ptracking", "/youtubei/v1/log_event",
        "/get_midroll_info", "adformat=", "ad_type=", "adsense", "doubleclick",
        "preroll", "vast.xml", "vmap.xml", "popunder", "pop.js", "banner_ad", "/ads/", "advert"
    };

    private static final String LIVE_HOSTS_FILE = "adhosts_live.txt";
    private static final String GITHUB_ADLIST_URL =
        "https://raw.githubusercontent.com/anudeepND/blacklist/master/adservers.txt";

    public static void init(Context context) {
        if (!initialized.compareAndSet(false, true)) return;
        Context appCtx = context.getApplicationContext();
        new Thread(() -> {
            File liveFile = new File(appCtx.getFilesDir(), LIVE_HOSTS_FILE);
            if (liveFile.exists() && liveFile.length() > 10000) {
                loadFromFile(liveFile);
            } else {
                loadFromAsset(appCtx);
            }
        }, "AdBlockerLoader").start();
    }

    private static void loadFromAsset(Context appCtx) {
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(appCtx.getAssets().open("adhosts.txt"), StandardCharsets.UTF_8), 16384)) {
            String line;
            while ((line = br.readLine()) != null) {
                if (!line.isEmpty()) BLOCKED_DOMAINS.add(line);
            }
        } catch (Exception ignored) {}
    }

    private static void loadFromFile(File f) {
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8), 16384)) {
            String line;
            while ((line = br.readLine()) != null) {
                if (!line.isEmpty()) BLOCKED_DOMAINS.add(line);
            }
        } catch (Exception ignored) {}
    }

    /** Downloads fresh ad/popunder domains straight from GitHub onto TV storage */
    public static int updateFromGitHub(Context context) {
        Context appCtx = context.getApplicationContext();
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(GITHUB_ADLIST_URL).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(12000);
            conn.setRequestProperty("User-Agent", "BraveTV/5.0");
            if (conn.getResponseCode() != 200) return -1;

            File tmp = new File(appCtx.getFilesDir(), LIVE_HOSTS_FILE + ".tmp");
            int count = 0;
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8), 16384);
                 FileOutputStream fos = new FileOutputStream(tmp)) {
                String line;
                while ((line = br.readLine()) != null) {
                    String l = line.trim().toLowerCase();
                    if (l.isEmpty() || l.startsWith("#")) continue;
                    String[] parts = l.split("\\s+");
                    String dom = parts.length >= 2 ? parts[1] : parts[0];
                    if (dom.contains(".") && !dom.equals("localhost")
                        && !dom.contains("animepahe") && !dom.contains("kwik")
                        && !dom.contains("spotify") && !dom.contains("crunchyroll")
                        && !dom.contains("youtube")) {
                        BLOCKED_DOMAINS.add(dom);
                        fos.write((dom + "\n").getBytes(StandardCharsets.UTF_8));
                        count++;
                    }
                }
            }
            if (count > 1000) {
                File target = new File(appCtx.getFilesDir(), LIVE_HOSTS_FILE);
                if (target.exists()) target.delete();
                tmp.renameTo(target);
            }
            return count;
        } catch (Exception e) {
            return -1;
        }
    }

    public static int getRuleCount() {
        return BLOCKED_DOMAINS.size();
    }

    /** Fast-path check using Android's already-parsed Uri (avoids re-parsing on every request) */
    public static boolean isAdUri(Uri uri) {
        if (uri == null) return false;
        String host = uri.getHost();
        if (host != null) {
            String h = host.toLowerCase();
            if (BLOCKED_DOMAINS.contains(h)) return true;
            int dot = h.indexOf('.');
            while (dot > 0) {
                if (BLOCKED_DOMAINS.contains(h.substring(dot + 1))) return true;
                dot = h.indexOf('.', dot + 1);
            }
        }
        String path = uri.getPath();
        if (path != null) {
            String lp = path.toLowerCase();
            // Skip fragment scan for static video/font/image assets
            if (lp.endsWith(".ts") || lp.endsWith(".m3u8") || lp.endsWith(".mp4")
                || lp.endsWith(".woff2") || lp.endsWith(".png") || lp.endsWith(".jpg") || lp.endsWith(".webp")) {
                return false;
            }
        }
        String lower = uri.toString().toLowerCase();
        for (String frag : BLOCKED_URL_FRAGMENTS) {
            if (lower.contains(frag)) return true;
        }
        return false;
    }

    public static boolean isAdUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        try {
            return isAdUri(Uri.parse(url));
        } catch (Exception e) {
            return false;
        }
    }

    public static WebResourceResponse createEmptyResponse() {
        blockedCount.incrementAndGet();
        return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
    }

    public static int getBlockedCount() {
        return blockedCount.get();
    }

    public static String getCosmeticAdBlockJs() {
        return "(function(){"
            + "if(window.__btvShield) return; window.__btvShield=true;"
            + "window.open=function(){return null;};"
            + "const css = '"
            + ".ytp-ad-module,.ytp-ad-overlay-container,.ytp-ad-player-overlay,#player-ads,ytd-ad-slot-renderer,"
            + "ytd-promoted-sparkles-web-renderer,ytd-display-ad-renderer,ytd-companion-slot-renderer,"
            + "ytd-banner-promo-renderer,ytm-promoted-sparkles-web-renderer,.ad-showing .ytp-ad-text,"
            + "[id^=\"google_ads_\"],[class*=\"ad-banner\"],[class*=\"ad-container\"]{display:none!important;}"
            + "';"
            + "const st=document.createElement('style'); st.textContent=css; (document.head||document.documentElement).appendChild(st);"
            + "if(location.hostname.indexOf('youtube.com')>=0){"
            + "  setInterval(function(){"
            + "    try{"
            + "      const skip=document.querySelector('.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-skip-ad-button');"
            + "      if(skip) skip.click();"
            + "      const adPlaying=document.querySelector('.ad-showing video');"
            + "      if(adPlaying && isFinite(adPlaying.duration) && adPlaying.duration>0){"
            + "        adPlaying.muted=true; adPlaying.currentTime=adPlaying.duration;"
            + "      }"
            + "    }catch(e){}"
            + "  }, 600);"
            + "}"
            + "})();";
    }
}

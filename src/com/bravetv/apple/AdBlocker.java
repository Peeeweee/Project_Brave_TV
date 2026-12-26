package com.bravetv.apple;

import android.content.Context;
import android.net.Uri;
import android.webkit.WebResourceResponse;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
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

    public static void init(Context context) {
        if (!initialized.compareAndSet(false, true)) return;
        Context appCtx = context.getApplicationContext();
        new Thread(() -> {
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(appCtx.getAssets().open("adhosts.txt"), StandardCharsets.UTF_8), 16384)) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (!line.isEmpty()) {
                        BLOCKED_DOMAINS.add(line);
                    }
                }
            } catch (Exception ignored) {}
        }, "AdBlockerLoader").start();
    }

    public static int getRuleCount() {
        return BLOCKED_DOMAINS.size();
    }

    public static boolean isAdUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        String lower = url.toLowerCase();

        try {
            Uri uri = Uri.parse(lower);
            String host = uri.getHost();
            if (host != null) {
                if (BLOCKED_DOMAINS.contains(host)) return true;
                int dot = host.indexOf('.');
                while (dot > 0) {
                    String parent = host.substring(dot + 1);
                    if (BLOCKED_DOMAINS.contains(parent)) return true;
                    dot = host.indexOf('.', dot + 1);
                }
            }
        } catch (Exception ignored) {}

        for (String frag : BLOCKED_URL_FRAGMENTS) {
            if (lower.contains(frag)) return true;
        }
        return false;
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
            + "setInterval(function(){"
            + "  try{"
            + "    const skip=document.querySelector('.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-skip-ad-button');"
            + "    if(skip) skip.click();"
            + "    const adPlaying=document.querySelector('.ad-showing video');"
            + "    if(adPlaying && isFinite(adPlaying.duration) && adPlaying.duration>0){"
            + "      adPlaying.muted=true; adPlaying.currentTime=adPlaying.duration;"
            + "    }"
            + "  }catch(e){}"
            + "}, 500);"
            + "})();";
    }
}

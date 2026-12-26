package com.bravetv.apple;

import android.net.Uri;
import android.webkit.WebResourceResponse;

import java.io.ByteArrayInputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Lightweight, zero-overhead network-level Ad & Tracker Blocker.
 * Runs directly inside WebViewClient.shouldInterceptRequest() so ads never even download.
 */
public class AdBlocker {
    private static final AtomicInteger blockedCount = new AtomicInteger(0);

    private static final Set<String> BLOCKED_DOMAINS = new HashSet<>(Arrays.asList(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "tpc.googlesyndication.com",
        "ade.googlesyndication.com",
        "ad.doubleclick.net",
        "googleads.g.doubleclick.net",
        "pubads.g.doubleclick.net",
        "securepubads.g.doubleclick.net",
        "static.doubleclick.net",
        "m.doubleclick.net",
        "google-analytics.com",
        "analytics.google.com",
        "googletagmanager.com",
        "googletagservices.com",
        "adnxs.com",
        "adsrvr.org",
        "amazon-adsystem.com",
        "criteo.com",
        "criteo.net",
        "outbrain.com",
        "taboola.com",
        "scorecardresearch.com",
        "quantserve.com",
        "moatads.com",
        "rubiconproject.com",
        "openx.net",
        "pubmatic.com",
        "casalemedia.com",
        "indexww.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "exoclick.com",
        "juicyads.com",
        "trafficjunky.net",
        "zedo.com",
        "adcolony.com",
        "applovin.com",
        "unityads.unity3d.com",
        "facebook.net",
        "connect.facebook.net",
        "ads-twitter.com",
        "ads.yahoo.com",
        "advertising.com",
        "fwmrm.net",
        "v.fwmrm.net",
        "imasdk.googleapis.com",
        "s0.2mdn.net",
        "innovid.com",
        "spotxchange.com",
        "springserve.com",
        "tremorhub.com",
        "bidswitch.net",
        "demdex.net",
        "krxd.net",
        "bluekai.com",
        "omtrdc.net",
        "hotjar.com",
        "sentry.io",
        "braze.com",
        "branch.io",
        "adjust.com",
        "appsflyer.com",
        "crunchyroll.com/ads",
        "adsterra.com",
        "highrevenuegate.com",
        "profitablegate.com",
        "monetag.com",
        "hilltopads.net",
        "clickadu.com",
        "onclickalgo.com",
        "onclickmax.com",
        "acscdn.com",
        "a-ads.com",
        "exosrv.com",
        "realsrv.com",
        "tsyndicate.com",
        "magsrv.com",
        "bidgear.com",
        "adskeeper.com",
        "mgid.com",
        "dtscout.com",
        "mc.yandex.ru",
        "histats.com",
        "adspyglass.com",
        "betterbanners.org",
        "alwingulla.com",
        "glizauvo.net",
        "inpagepush.com",
        "pushame.com",
        "pushub.net",
        "syndication.realsrv.com"
    ));

    private static final String[] BLOCKED_URL_FRAGMENTS = new String[] {
        "/pagead/",
        "/api/stats/ads",
        "/ptracking",
        "/youtubei/v1/log_event",
        "/get_midroll_info",
        "adformat=",
        "ad_type=",
        "adsense",
        "doubleclick",
        "preroll",
        "vast.xml",
        "vmap.xml",
        "popunder",
        "pop.js",
        "banner_ad",
        "/ads/",
        "advert"
    };

    public static boolean isAdUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        String lower = url.toLowerCase();

        try {
            Uri uri = Uri.parse(lower);
            String host = uri.getHost();
            if (host != null) {
                if (BLOCKED_DOMAINS.contains(host)) return true;
                // Check parent domains (e.g. sub.doubleclick.net -> doubleclick.net)
                int dot = host.indexOf('.');
                while (dot > 0) {
                    String parent = host.substring(dot + 1);
                    if (BLOCKED_DOMAINS.contains(parent)) return true;
                    dot = host.indexOf('.', dot + 1);
                }
            }
        } catch (Exception ignored) {}

        for (String frag : BLOCKED_URL_FRAGMENTS) {
            if (lower.contains(frag)) {
                return true;
            }
        }
        return false;
    }

    public static WebResourceResponse createEmptyResponse() {
        blockedCount.incrementAndGet();
        return new WebResourceResponse(
            "text/plain",
            "utf-8",
            new ByteArrayInputStream(new byte[0])
        );
    }

    public static int getBlockedCount() {
        return blockedCount.get();
    }

    /**
     * Injected into pages to hide leftover ad containers and auto-skip any YouTube video ads.
     */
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

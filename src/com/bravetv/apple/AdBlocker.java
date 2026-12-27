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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Heavy-duty, O(1) network & cosmetic Ad / Pop-Under / Click-Hijack Blocker.
 * Bundles 164,000+ domains from uBlockOrigin/uAssets (filters + badware),
 * hagezi/dns-blocklists (pro.mini), and anudeepND/blacklist.
 */
public class AdBlocker {
    private static final AtomicInteger blockedCount = new AtomicInteger(0);
    private static final AtomicBoolean initialized = new AtomicBoolean(false);
    private static final Set<String> BLOCKED_DOMAINS = ConcurrentHashMap.newKeySet(180000);

    private static final String LIVE_HOSTS_FILE = "adhosts_live.txt";
    private static final String[] GITHUB_FILTER_URLS = new String[] {
        "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/filters.txt",
        "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/badware.txt",
        "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock/pro.mini.txt",
        "https://raw.githubusercontent.com/anudeepND/blacklist/master/adservers.txt"
    };

    private static final Pattern ABP_DOMAIN_PATTERN = Pattern.compile("^\\|\\|([a-z0-9.-]+\\.[a-z]{2,})\\^");
    private static final Pattern HOSTS_DOMAIN_PATTERN = Pattern.compile("^(?:0\\.0\\.0\\.0|127\\.0\\.0\\.1)\\s+([a-z0-9.-]+\\.[a-z]{2,})");

    static {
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
                new InputStreamReader(appCtx.getAssets().open("adhosts.txt"), StandardCharsets.UTF_8), 32768)) {
            String line;
            while ((line = br.readLine()) != null) {
                if (!line.isEmpty()) BLOCKED_DOMAINS.add(line);
            }
        } catch (Exception ignored) {}
    }

    private static void loadFromFile(File f) {
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8), 32768)) {
            String line;
            while ((line = br.readLine()) != null) {
                if (!line.isEmpty()) BLOCKED_DOMAINS.add(line);
            }
        } catch (Exception ignored) {}
    }

    /** Downloads fresh uBlockOrigin + HaGeZi + anudeepND filter lists from GitHub onto TV storage */
    public static int updateFromGitHub(Context context) {
        Context appCtx = context.getApplicationContext();
        File tmp = new File(appCtx.getFilesDir(), LIVE_HOSTS_FILE + ".tmp");
        int added = 0;
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            for (String urlStr : GITHUB_FILTER_URLS) {
                try {
                    HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(15000);
                    conn.setRequestProperty("User-Agent", "BraveTV/6.1");
                    if (conn.getResponseCode() != 200) continue;

                    try (BufferedReader br = new BufferedReader(
                            new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8), 32768)) {
                        String line;
                        while ((line = br.readLine()) != null) {
                            String l = line.trim().toLowerCase();
                            if (l.isEmpty() || l.startsWith("!") || l.startsWith("#") || l.startsWith("@@")) continue;
                            String dom = null;
                            Matcher m1 = ABP_DOMAIN_PATTERN.matcher(l);
                            if (m1.find()) {
                                dom = m1.group(1);
                            } else {
                                Matcher m2 = HOSTS_DOMAIN_PATTERN.matcher(l);
                                if (m2.find()) dom = m2.group(1);
                            }
                            if (dom != null && !isProtectedDomain(dom)) {
                                if (BLOCKED_DOMAINS.add(dom)) {
                                    fos.write((dom + "\n").getBytes(StandardCharsets.UTF_8));
                                    added++;
                                }
                            }
                        }
                    }
                } catch (Exception ignored) {}
            }
            if (added > 1000) {
                File target = new File(appCtx.getFilesDir(), LIVE_HOSTS_FILE);
                if (target.exists()) target.delete();
                tmp.renameTo(target);
            }
            return BLOCKED_DOMAINS.size();
        } catch (Exception e) {
            return -1;
        }
    }

    private static boolean isProtectedDomain(String d) {
        return d.equals("localhost") || d.contains("animepahe") || d.contains("kwik")
            || d.contains("spotify") || d.contains("crunchyroll") || d.contains("youtube")
            || d.contains("google.com") || d.contains("streameast") || d.contains("tiktok")
            || d.contains("instagram") || d.contains("facebook") || d.contains("snapchat");
    }

    public static int getRuleCount() {
        return BLOCKED_DOMAINS.size();
    }

    public static void recordBlockedRedirect() {
        blockedCount.incrementAndGet();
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

    /**
     * Cosmetic ad-hiding + Aggressive Invisible Click-Hijack Overlay Neutralizer.
     * Zero idle timers on non-YouTube sites (runs once on load + on click capture).
     */
    public static String getCosmeticAdBlockJs(boolean aggressive) {
        String aggressiveJs = aggressive
            ? "var __h=(location.hostname||'').toLowerCase();"
            + "var __cleanSite=(__h.indexOf('google.')>=0||__h.indexOf('duckduckgo.')>=0||__h.indexOf('youtube.')>=0||__h.indexOf('spotify.')>=0||__h.indexOf('crunchyroll.')>=0||__h.indexOf('github.')>=0);"
            + "function rootDom(h){var p=(h||'').toLowerCase().split('.');return p.length>=2?p.slice(-2).join('.'):h;}"
            + "function scrubOverlays(){"
            + "  if(__cleanSite) return;"
            + "  try{"
            + "    var vw=window.innerWidth||1280, vh=window.innerHeight||720;"
            + "    var els=document.querySelectorAll('div,a,section,aside');"
            + "    for(var i=0;i<els.length;i++){"
            + "      var el=els[i];"
            + "      var cs=window.getComputedStyle(el);"
            + "      if(cs.position!=='fixed' && cs.position!=='absolute') continue;"
            + "      var z=parseInt(cs.zIndex,10)||0;"
            + "      if(z<99) continue;"
            + "      var r=el.getBoundingClientRect();"
            + "      if(r.width>=vw*0.55 && r.height>=vh*0.50){"
            + "        if(el.querySelector('video,iframe,input,form')) continue;"
            + "        var bg=cs.backgroundColor||'';"
            + "        var op=parseFloat(cs.opacity);"
            + "        var isTransparent=(op<=0.08 || bg==='transparent' || bg==='rgba(0, 0, 0, 0)');"
            + "        if(isTransparent || el.tagName==='A'){"
            + "          el.style.setProperty('display','none','important');"
            + "          el.style.setProperty('pointer-events','none','important');"
            + "        }"
            + "      }"
            + "    }"
            + "  }catch(e){}"
            + "}"
            + "if(!__cleanSite){"
            + "  scrubOverlays();"
            + "  setTimeout(scrubOverlays, 1200);"
            + "  document.addEventListener('click',function(e){"
            + "    try{"
            + "      scrubOverlays();"
            + "      var a=e.target && e.target.closest ? e.target.closest('a[href]') : null;"
            + "      if(!a) return;"
            + "      var u=new URL(a.href, location.href);"
            + "      var sameRoot=rootDom(u.hostname)===rootDom(location.hostname);"
            + "      if(!sameRoot && (a.target==='_blank' || a.rel.indexOf('noopener')>=0)){"
            + "        var h=u.hostname.toLowerCase();"
            + "        if(h.indexOf('google.')<0 && h.indexOf('spotify.')<0 && h.indexOf('youtube.')<0 && h.indexOf('crunchyroll.')<0 && h.indexOf('kwik.')<0 && h.indexOf('stream')<0 && h.indexOf('embed')<0){"
            + "          e.preventDefault(); e.stopPropagation(); e.stopImmediatePropagation();"
            + "        }"
            + "      }"
            + "    }catch(err){}"
            + "  }, true);"
            + "}"
            : "";

        return "(function(){"
            + "if(window.__btvShield) return; window.__btvShield=true;"
            + "window.open=function(){return null;};"
            + "const css = '"
            + ".ytp-ad-module,.ytp-ad-overlay-container,.ytp-ad-player-overlay,#player-ads,ytd-ad-slot-renderer,"
            + "ytd-promoted-sparkles-web-renderer,ytd-display-ad-renderer,ytd-companion-slot-renderer,"
            + "ytd-banner-promo-renderer,ytm-promoted-sparkles-web-renderer,.ad-showing .ytp-ad-text,"
            + "[id^=\"google_ads_\"],[class*=\"ad-banner\"],[class*=\"ad-container\"],[class*=\"popunder\"],"
            + "ins.adsbygoogle,iframe[src*=\"doubleclick\"],iframe[src*=\"googlesyndication\"]{display:none!important;}"
            + "';"
            + "const st=document.createElement('style'); st.textContent=css; (document.head||document.documentElement).appendChild(st);"
            + aggressiveJs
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

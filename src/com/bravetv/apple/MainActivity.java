package com.bravetv.apple;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ComponentCallbacks2;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.JsResult;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final String PORTAL_URL = "file:///android_asset/portal.html";
    private static final int MAX_TABS = 6;

    private static final String UA_TV =
        "Mozilla/5.0 (PlayStation; PlayStation 5/2.26) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/13.0 Safari/605.1.15";

    private static final String UA_MAC_DESKTOP =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36";

    private static final String UA_MOBILE =
        "Mozilla/5.0 (Linux; Android 11; Pixel 5) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36";

    // Clean Firefox Desktop UA for OAuth pages (accounts.google.com, Spotify login)
    // Avoids Chromium Sec-CH-UA "Android WebView" mismatch that triggers "browser may not be secure"
    private static final String UA_AUTH_FIREFOX =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:133.0) Gecko/20100101 Firefox/133.0";

    private static class TabEntry {
        WebView webView;
        Bundle savedState;
        boolean frozen = false;
        boolean onPortal = true;
        boolean youtubeTvMode = false;
        boolean isPrivate = false;
        boolean cinemaMode = false;
        boolean isPlaying = false;
        int zoomPercent = 100;
        String viewMode = "auto";
        String title = "Home";
        String url = PORTAL_URL;
    }

    private final List<TabEntry> tabs = new ArrayList<>();
    private int activeTabIndex = 0;

    private FrameLayout rootLayout;
    private FrameLayout webContainer;
    private SmoothCursorView cursorView;
    private BookmarksStore bookmarksStore;
    private TvRemoteServer remoteServer;

    private View customVideoView;
    private WebChromeClient.CustomViewCallback customViewCallback;

    private LinearLayout controlBar;
    private EditText urlInput;
    private TextView shieldPill;
    private TextView modeBtn;
    private TextView tabBtn;
    private TextView toastPill;
    private View loadingBar;
    private boolean barVisible = false;

    private String spatialNavJs = "";
    private String tvReactiveJs = "";
    private String spotifyTvJs = "";
    private String sitePolishJs = "";
    private String socialTvJs = "";
    private String widevineJs = "";
    private boolean backLongPressed = false;
    private float density = 2.0f;

    // Live Video Scrubber Telemetry (polled lightly every 2s when on a webpage)
    private volatile float liveVideoTime = 0f;
    private volatile float liveVideoDuration = 0f;
    private volatile boolean liveVideoPaused = true;
    private volatile boolean liveHasVideo = false;
    private AudioManager audioManager;

    private final Runnable videoPollRunnable = new Runnable() {
        @Override
        public void run() {
            TabEntry cur = activeTab();
            boolean remoteActive = (remoteServer != null && remoteServer.isRemoteRecentlyActive());
            if (remoteActive && cur != null && !cur.onPortal && cur.webView != null) {
                String js = "(function(){"
                    + "function fv(d){var v=d.querySelector('video');if(v&&isFinite(v.duration)&&v.duration>0)return v;"
                    + "var ifs=d.querySelectorAll('iframe');for(var i=0;i<ifs.length;i++){try{var iv=fv(ifs[i].contentDocument);if(iv)return iv;}catch(e){}}return null;}"
                    + "var v=fv(document);if(!v)return '0|0|1|0';"
                    + "return Math.floor(v.currentTime)+'|'+Math.floor(v.duration)+'|'+(v.paused?1:0)+'|1';})();";
                cur.webView.evaluateJavascript(js, val -> {
                    if (val == null) return;
                    String clean = val.replace("\"", "");
                    String[] p = clean.split("\\|");
                    if (p.length == 4) {
                        try {
                            liveVideoTime = Float.parseFloat(p[0]);
                            liveVideoDuration = Float.parseFloat(p[1]);
                            liveVideoPaused = "1".equals(p[2]);
                            liveHasVideo = "1".equals(p[3]);
                            cur.isPlaying = liveHasVideo && !liveVideoPaused;
                        } catch (Exception ignored) {}
                    }
                });
            } else {
                liveHasVideo = false;
                liveVideoTime = 0f;
                liveVideoDuration = 0f;
            }
            handler.postDelayed(this, 2000);
        }
    };

    // Sleep Timer
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long sleepEndTimeMs = 0L;
    private final Runnable sleepRunnable = () -> {
        sleepEndTimeMs = 0L;
        executeVideoCommand("pause");
        showToast("Sleep Timer finished — closing Brave");
        handler.postDelayed(this::finish, 1200);
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        density = getResources().getDisplayMetrics().density;

        AdBlocker.init(this);
        bookmarksStore = new BookmarksStore(this);
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        spatialNavJs = loadAssetText("spatial_nav.js");
        tvReactiveJs = loadAssetText("tv_reactive.js");
        spotifyTvJs = loadAssetText("spotify_tv.js");
        sitePolishJs = loadAssetText("site_tv_polish.js");
        socialTvJs = loadAssetText("social_tv.js");
        widevineJs = loadAssetText("widevine_robustness.js");

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        hideSystemUi();

        rootLayout = new FrameLayout(this);
        rootLayout.setBackgroundColor(Color.parseColor("#141519"));

        webContainer = new FrameLayout(this);
        rootLayout.addView(webContainer, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));

        cursorView = new SmoothCursorView(this);
        rootLayout.addView(cursorView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));

        buildBraveControlBar();
        buildToastPill();
        buildLoadingBar();
        setContentView(rootLayout);

        createNewTab(PORTAL_URL, true, false);
        startRemoteServer();
        handler.postDelayed(videoPollRunnable, 2000);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacks(sleepRunnable);
        handler.removeCallbacks(videoPollRunnable);
        if (remoteServer != null) remoteServer.stop();
        for (TabEntry tab : tabs) {
            if (tab.webView != null) tab.webView.destroy();
        }
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            freezeBackgroundTabs(false);
        }
    }

    private int freezeBackgroundTabs(boolean clearActiveCache) {
        int frozenNow = 0;
        for (int i = 0; i < tabs.size(); i++) {
            if (i == activeTabIndex) {
                if (clearActiveCache && tabs.get(i).webView != null) {
                    tabs.get(i).webView.clearCache(false);
                }
                continue;
            }
            TabEntry t = tabs.get(i);
            if (!t.frozen && t.webView != null && !t.isPlaying) {
                Bundle b = new Bundle();
                t.webView.saveState(b);
                t.savedState = b;
                t.frozen = true;
                webContainer.removeView(t.webView);
                t.webView.destroy();
                t.webView = null;
                frozenNow++;
            }
        }
        return frozenNow;
    }

    private long getAvailableRamMb() {
        try {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            if (am != null) {
                am.getMemoryInfo(mi);
                return mi.availMem / (1024L * 1024L);
            }
        } catch (Exception ignored) {}
        return 0L;
    }

    private TabEntry activeTab() {
        if (tabs.isEmpty()) return null;
        if (activeTabIndex < 0 || activeTabIndex >= tabs.size()) activeTabIndex = 0;
        return tabs.get(activeTabIndex);
    }

    private WebView activeWebView() {
        TabEntry t = activeTab();
        return t != null ? t.webView : null;
    }

    private TabEntry createNewTab(String initialUrl, boolean switchToIt, boolean isPrivate) {
        if (tabs.size() >= MAX_TABS) {
            int victim = (activeTabIndex == 0) ? 1 : 0;
            closeTab(victim);
        }
        // Proactively freeze older idle tabs when >2 live tabs exist on 2GB RAM TV
        if (tabs.size() >= 2) {
            freezeBackgroundTabs(false);
        }

        TabEntry entry = new TabEntry();
        entry.isPrivate = isPrivate;
        entry.webView = createConfiguredWebView(entry);
        tabs.add(entry);
        webContainer.addView(entry.webView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));

        if (switchToIt) {
            switchToTab(tabs.size() - 1);
        } else {
            entry.webView.setVisibility(View.GONE);
        }

        if (PORTAL_URL.equals(initialUrl)) {
            openPortalInTab(entry);
        } else {
            navigateInTab(entry, initialUrl);
        }
        updateToolbarBadges();
        return entry;
    }

    private WebView createConfiguredWebView(TabEntry entry) {
        boolean isPrivate = entry.isPrivate;
        WebView wv = new WebView(this);
        wv.setBackgroundColor(Color.parseColor("#141519"));
        wv.setFocusable(true);
        wv.setFocusableInTouchMode(true);
        wv.setLayerType(View.LAYER_TYPE_HARDWARE, null);

        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setOffscreenPreRaster(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        s.setUserAgentString(UA_MAC_DESKTOP);
        if (isPrivate) {
            s.setCacheMode(WebSettings.LOAD_NO_CACHE);
            s.setSaveFormData(false);
        }

        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true);

        wv.addJavascriptInterface(new BraveTVBridge(), "BraveTVBridge");

        wv.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (request != null && request.getUrl() != null) {
                    Uri u = request.getUrl();
                    if (!"file".equals(u.getScheme()) && AdBlocker.isAdUri(u)) {
                        return AdBlocker.createEmptyResponse();
                    }
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request == null || request.getUrl() == null) return false;
                String url = request.getUrl().toString();
                if (AdBlocker.isAdUrl(url)) {
                    AdBlocker.recordBlockedRedirect();
                    return true;
                }

                // Aggressive Anti-Hijack Redirect Guard: stops streameast-style off-domain pop-under redirects!
                if (bookmarksStore.isAggressiveShield() && request.isForMainFrame() && !entry.onPortal) {
                    String curHost = extractRawHost(entry.url);
                    String nextHost = extractRawHost(url);
                    if (!curHost.isEmpty() && !nextHost.isEmpty()) {
                        String curRoot = extractRootDomain(curHost);
                        String nextRoot = extractRootDomain(nextHost);
                        boolean fromSearch = curRoot.equals("google.com") || curRoot.equals("duckduckgo.com");
                        if (!fromSearch && !curRoot.equals(nextRoot) && !isAuthUrl(url) && !isTrustedNavHost(nextHost)) {
                            if (!request.hasGesture() || request.isRedirect() || isSuspiciousRedirect(url)) {
                                AdBlocker.recordBlockedRedirect();
                                showToast("Blocked redirect hijack");
                                updateToolbarBadges();
                                return true;
                            }
                        }
                    }
                }

                // Automatically switch to clean Firefox Auth UA on Google/OAuth login pages
                if (isAuthUrl(url)) {
                    if (!UA_AUTH_FIREFOX.equals(view.getSettings().getUserAgentString())) {
                        view.getSettings().setUserAgentString(UA_AUTH_FIREFOX);
                        view.loadUrl(url);
                        return true;
                    }
                } else if (!entry.youtubeTvMode && UA_AUTH_FIREFOX.equals(view.getSettings().getUserAgentString())) {
                    view.getSettings().setUserAgentString(UA_MAC_DESKTOP);
                }
                return false;
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                if (url != null && !url.startsWith("file://") && !widevineJs.isEmpty()) {
                    view.evaluateJavascript(widevineJs, null);
                }
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                // Gracefully recover if Android's Low Memory Killer kills a heavy tab renderer!
                runOnUiThread(() -> {
                    String recoverUrl = (entry.url != null && !entry.url.isEmpty()) ? entry.url : PORTAL_URL;
                    webContainer.removeView(view);
                    try { view.destroy(); } catch (Exception ignored) {}
                    entry.webView = createConfiguredWebView(entry);
                    webContainer.addView(entry.webView, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    ));
                    if (entry == activeTab()) {
                        cursorView.attachTargetView(entry.webView);
                        showToast("Recovered tab after low memory");
                    }
                    if (PORTAL_URL.equals(recoverUrl)) openPortalInTab(entry);
                    else navigateInTab(entry, recoverUrl);
                });
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (url == null) return;
                entry.url = url;
                String pageTitle = view.getTitle();
                if (url.startsWith("file:///android_asset/portal.html")) {
                    entry.onPortal = true;
                    entry.youtubeTvMode = false;
                    entry.title = "Home";
                    if (entry == activeTab()) {
                        cursorView.setCursorEnabled(false);
                        view.evaluateJavascript("if(window.refreshStatus) window.refreshStatus();", null);
                    }
                } else {
                    entry.onPortal = false;
                    entry.title = (pageTitle != null && !pageTitle.trim().isEmpty()) ? pageTitle.trim() : extractShortHost(url);
                    if (!entry.isPrivate) {
                        bookmarksStore.recordVisit(entry.title, url);
                    }
                    view.evaluateJavascript(AdBlocker.getCosmeticAdBlockJs(bookmarksStore.isAggressiveShield()), null);
                    if (!widevineJs.isEmpty()) {
                        view.evaluateJavascript(widevineJs, null);
                    }
                    if (!sitePolishJs.isEmpty()) {
                        view.evaluateJavascript(sitePolishJs, null);
                    }
                    if (url.contains("open.spotify.com") && !spotifyTvJs.isEmpty()) {
                        view.evaluateJavascript(spotifyTvJs, null);
                    }
                    if (isSocialUrl(url) && !socialTvJs.isEmpty()) {
                        view.evaluateJavascript(socialTvJs, null);
                    }
                    if (!entry.youtubeTvMode) {
                        applyZoomToWebView(entry, entry.zoomPercent);
                    }
                    if (entry.youtubeTvMode) {
                        view.evaluateJavascript(
                            "(function(){var vp=document.querySelector('meta[name=\"viewport\"]');if(!vp){vp=document.createElement('meta');vp.name='viewport';(document.head||document.documentElement).appendChild(vp);}vp.content='width=1920,initial-scale=1.0';document.documentElement.style.overflow='hidden';})();",
                            null
                        );
                    } else if (entry == activeTab() && !cursorView.isCursorEnabled()) {
                        if (!spatialNavJs.isEmpty()) view.evaluateJavascript(spatialNavJs, null);
                        if (!tvReactiveJs.isEmpty()) view.evaluateJavascript(tvReactiveJs, null);
                    }
                    if (entry == activeTab()) {
                        updateToolbarBadges();
                        if (urlInput != null && !urlInput.hasFocus()) {
                            urlInput.setText(url);
                        }
                    }
                }
            }
        });

        wv.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(PermissionRequest request) {
                // Grant Widevine DRM (RESOURCE_PROTECTED_MEDIA_ID) for Spotify Web, Crunchyroll & DRM streams!
                if (request == null) return;
                runOnUiThread(() -> {
                    String[] res = request.getResources();
                    if (res != null) {
                        for (String r : res) {
                            if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(r)) {
                                request.grant(new String[] { PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID });
                                return;
                            }
                        }
                    }
                    request.deny();
                });
            }

            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (entry == activeTab()) {
                    updateLoadingBar(newProgress, entry.isPrivate);
                }
            }

            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, android.os.Message resultMsg) {
                // Smart popup filter: allow legitimate OAuth login popups (Google/Spotify/Crunchyroll), block all ad popunders!
                if (!isUserGesture) return false;
                WebView transport = new WebView(MainActivity.this);
                transport.setWebViewClient(new WebViewClient() {
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView temp, WebResourceRequest req) {
                        String u = (req != null && req.getUrl() != null) ? req.getUrl().toString() : "";
                        if (!u.isEmpty() && !AdBlocker.isAdUrl(u) && isAuthUrl(u)) {
                            view.getSettings().setUserAgentString(UA_AUTH_FIREFOX);
                            view.loadUrl(u);
                        }
                        temp.destroy();
                        return true;
                    }
                });
                WebView.WebViewTransport t = (WebView.WebViewTransport) resultMsg.obj;
                t.setWebView(transport);
                resultMsg.sendToTarget();
                return true;
            }

            @Override
            public boolean onJsAlert(WebView view, String url, String message, JsResult result) {
                if (result != null) result.cancel();
                return true;
            }

            @Override
            public boolean onJsConfirm(WebView view, String url, String message, JsResult result) {
                if (result != null) result.cancel();
                return true;
            }

            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customVideoView != null) {
                    callback.onCustomViewHidden();
                    return;
                }
                customVideoView = view;
                customViewCallback = callback;
                setControlBarVisible(false);
                // Insert fullscreen video BELOW cursorView so the auto-hiding cursor works ON TOP of fullscreen controls!
                int cursorIdx = rootLayout.indexOfChild(cursorView);
                rootLayout.addView(customVideoView, Math.max(0, cursorIdx), new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                ));
                cursorView.attachTargetView(customVideoView);
                cursorView.setCursorEnabled(true);
                cursorView.bringToFront();
                toastPill.bringToFront();
                hideSystemUi();
                showToast("Fullscreen · Hold Arrows or iPhone Trackpad · BACK to exit");
            }

            @Override
            public void onHideCustomView() {
                if (customVideoView == null) return;
                rootLayout.removeView(customVideoView);
                customVideoView = null;
                if (customViewCallback != null) {
                    customViewCallback.onCustomViewHidden();
                    customViewCallback = null;
                }
                TabEntry cur = activeTab();
                if (cur != null) {
                    cursorView.attachTargetView(cur.webView);
                    cursorView.setCursorEnabled(!cur.onPortal && !cur.youtubeTvMode);
                }
                hideSystemUi();
            }
        });

        return wv;
    }

    private void switchToTab(int index) {
        if (index < 0 || index >= tabs.size()) return;
        activeTabIndex = index;
        for (int i = 0; i < tabs.size(); i++) {
            TabEntry t = tabs.get(i);
            boolean active = (i == activeTabIndex);
            if (active) {
                // Transparently restore frozen tab from Bundle!
                if (t.frozen || t.webView == null) {
                    t.webView = createConfiguredWebView(t);
                    webContainer.addView(t.webView, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    ));
                    t.frozen = false;
                    if (t.savedState != null) {
                        t.webView.restoreState(t.savedState);
                        t.savedState = null;
                    } else if (PORTAL_URL.equals(t.url)) {
                        openPortalInTab(t);
                    } else {
                        navigateInTab(t, t.url);
                    }
                }
                t.webView.setVisibility(View.VISIBLE);
                t.webView.onResume();
                t.webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
                cursorView.attachTargetView(customVideoView != null ? customVideoView : t.webView);
                cursorView.setPrivateTheme(t.isPrivate);
                cursorView.setCursorEnabled(!t.onPortal && !t.youtubeTvMode);
                applyToolbarTheme(t.isPrivate);
                t.webView.requestFocus();
                if (t.onPortal) {
                    t.webView.evaluateJavascript("if(window.refreshStatus) window.refreshStatus();", null);
                }
            } else if (t.webView != null) {
                t.webView.setVisibility(View.GONE);
                t.webView.onPause();
                t.webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_WAIVED, true);
            }
        }
        updateToolbarBadges();
    }

    private void closeTab(int index) {
        if (index < 0 || index >= tabs.size()) return;
        if (tabs.size() == 1) {
            openPortalInTab(tabs.get(0));
            return;
        }
        TabEntry removed = tabs.remove(index);
        if (removed.webView != null) {
            if (removed.isPrivate) {
                removed.webView.clearCache(true);
                removed.webView.clearHistory();
                CookieManager.getInstance().removeSessionCookies(null);
            }
            webContainer.removeView(removed.webView);
            removed.webView.destroy();
            removed.webView = null;
        }
        if (activeTabIndex >= tabs.size()) activeTabIndex = tabs.size() - 1;
        switchToTab(activeTabIndex);
    }

    private void openPortalInTab(TabEntry tab) {
        if (tab == null) return;
        tab.onPortal = true;
        tab.youtubeTvMode = false;
        tab.title = "Home";
        tab.url = PORTAL_URL;
        setControlBarVisible(false);
        if (tab == activeTab()) cursorView.setCursorEnabled(false);
        tab.webView.getSettings().setUserAgentString(UA_MAC_DESKTOP);
        tab.webView.setInitialScale(0);
        tab.webView.loadUrl(PORTAL_URL);
        tab.webView.requestFocus();
    }

    private void navigateInTab(TabEntry tab, String raw) {
        if (tab == null || raw == null || raw.trim().isEmpty()) return;
        String input = raw.trim();
        String url;
        boolean looksLikeUrl = input.startsWith("http://") || input.startsWith("https://")
            || input.matches("^[a-zA-Z0-9-]+(\\.[a-zA-Z]{2,})+.*");
        if (looksLikeUrl) {
            url = (input.startsWith("http://") || input.startsWith("https://")) ? input : ("https://" + input);
        } else if (tab.isPrivate) {
            // Private Mode perk: search privately via DuckDuckGo instead of Google
            url = "https://duckduckgo.com/?q=" + Uri.encode(input);
        } else {
            url = "https://www.google.com/search?q=" + Uri.encode(input);
        }

        tab.onPortal = false;
        tab.url = url;
        tab.viewMode = bookmarksStore.getViewModeForUrl(url);
        setControlBarVisible(false);

        boolean useTv = "tv".equals(tab.viewMode) || ("auto".equals(tab.viewMode) && url.contains("youtube.com/tv"));
        boolean useMobile = "mobile".equals(tab.viewMode);

        if (useTv) {
            tab.youtubeTvMode = true;
            tab.webView.getSettings().setUserAgentString(UA_TV);
            tab.webView.setInitialScale(Math.round(100f / density));
            if (tab == activeTab()) cursorView.setCursorEnabled(false);
            tab.webView.loadUrl(url);
            showToast("TV Mode · Native Arrows & OK");
        } else if (useMobile) {
            tab.youtubeTvMode = false;
            tab.cinemaMode = false;
            tab.zoomPercent = bookmarksStore.getZoomForUrl(url, 100);
            tab.webView.getSettings().setUserAgentString(UA_MOBILE);
            tab.webView.setInitialScale(0);
            if (tab == activeTab()) {
                cursorView.setCursorEnabled(true);
                cursorView.centerCursor();
            }
            tab.webView.loadUrl(url);
            showToast("Mobile View · Hold Arrows or Use iPhone Trackpad");
        } else {
            tab.youtubeTvMode = false;
            tab.cinemaMode = false;
            int defaultZoom = url.contains("open.spotify.com") ? 90 : (isSocialUrl(url) ? 95 : 100);
            tab.zoomPercent = bookmarksStore.getZoomForUrl(url, defaultZoom);
            tab.webView.getSettings().setUserAgentString(UA_MAC_DESKTOP);
            boolean isGoogle = url.contains("google.com");
            tab.webView.setInitialScale(isGoogle ? 0 : Math.round(140f / density));
            if (tab == activeTab()) {
                cursorView.setCursorEnabled(true);
                cursorView.centerCursor();
            }
            tab.webView.loadUrl(url);
            showToast(tab.isPrivate ? "Private Tab · DuckDuckGo + Zero History" : "Desktop View · Hold Arrows or Use iPhone Trackpad");
        }
        tab.webView.requestFocus();
    }

    private void startRemoteServer() {
        remoteServer = new TvRemoteServer(this, new TvRemoteServer.Listener() {
            @Override
            public String getStatusJson() {
                try {
                    JSONObject obj = new JSONObject();
                    TabEntry cur = activeTab();
                    obj.put("blocked", AdBlocker.getBlockedCount());
                    obj.put("rules", AdBlocker.getRuleCount());
                    obj.put("aggressive", bookmarksStore.isAggressiveShield());
                    obj.put("cursor", cursorView != null && cursorView.isCursorEnabled());
                    obj.put("portal", cur == null || cur.onPortal);
                    obj.put("isPrivate", cur != null && cur.isPrivate);
                    obj.put("currentUrl", cur != null ? cur.url : "");
                    obj.put("currentTitle", cur != null ? cur.title : "Home");
                    obj.put("zoom", cur != null ? cur.zoomPercent : 100);
                    obj.put("viewMode", cur != null ? cur.viewMode : "auto");
                    obj.put("freeRamMb", getAvailableRamMb());
                    obj.put("cinema", cur != null && cur.cinemaMode);
                    obj.put("hasVideo", liveHasVideo);
                    obj.put("videoTime", Math.round(liveVideoTime));
                    obj.put("videoDuration", Math.round(liveVideoDuration));
                    obj.put("videoPaused", liveVideoPaused);
                    if (audioManager != null) {
                        int maxVol = Math.max(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                        int curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                        obj.put("volPct", Math.round((curVol * 100f) / maxVol));
                        obj.put("volMuted", audioManager.isStreamMute(AudioManager.STREAM_MUSIC));
                    }
                    int sleepLeft = 0;
                    if (sleepEndTimeMs > System.currentTimeMillis()) {
                        sleepLeft = (int) Math.ceil((sleepEndTimeMs - System.currentTimeMillis()) / 60000.0);
                    }
                    obj.put("sleepMins", sleepLeft);
                    obj.put("activeTab", activeTabIndex);

                    JSONArray tabArr = new JSONArray();
                    for (int i = 0; i < tabs.size(); i++) {
                        TabEntry t = tabs.get(i);
                        JSONObject to = new JSONObject();
                        to.put("index", i);
                        to.put("title", t.title);
                        to.put("url", t.url);
                        to.put("active", i == activeTabIndex);
                        to.put("priv", t.isPrivate);
                        to.put("playing", t.isPlaying);
                        to.put("frozen", t.frozen);
                        tabArr.put(to);
                    }
                    obj.put("tabs", tabArr);
                    obj.put("pins", new JSONArray(bookmarksStore.getPinsJson()));
                    obj.put("history", new JSONArray(bookmarksStore.getHistoryJson()));
                    return obj.toString();
                } catch (Exception e) {
                    return "{\"blocked\":" + AdBlocker.getBlockedCount() + "}";
                }
            }

            @Override
            public void onRemoteKey(String key) {
                runOnUiThread(() -> {
                    int code = 0;
                    if ("UP".equals(key)) code = KeyEvent.KEYCODE_DPAD_UP;
                    else if ("DOWN".equals(key)) code = KeyEvent.KEYCODE_DPAD_DOWN;
                    else if ("LEFT".equals(key)) code = KeyEvent.KEYCODE_DPAD_LEFT;
                    else if ("RIGHT".equals(key)) code = KeyEvent.KEYCODE_DPAD_RIGHT;
                    else if ("OK".equals(key)) code = KeyEvent.KEYCODE_DPAD_CENTER;
                    else if ("BACK".equals(key)) code = KeyEvent.KEYCODE_BACK;
                    if (code != 0) {
                        dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
                        dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
                    }
                });
            }

            @Override
            public void onRemoteCursorMove(float dx, float dy) {
                runOnUiThread(() -> {
                    if (cursorView != null) cursorView.moveByRemote(dx, dy);
                });
            }

            @Override
            public void onRemoteTap() {
                runOnUiThread(() -> {
                    if (cursorView != null) cursorView.tapByRemote();
                });
            }

            @Override
            public void onRemoteScroll(int dy) {
                runOnUiThread(() -> {
                    if (cursorView != null) cursorView.scrollByWheel(dy);
                });
            }

            @Override
            public void onRemoteOpenUrl(String urlOrQuery, boolean newTab) {
                runOnUiThread(() -> {
                    if (newTab) {
                        createNewTab(urlOrQuery, true, false);
                    } else {
                        navigateInTab(activeTab(), urlOrQuery);
                    }
                });
            }

            @Override
            public void onRemoteText(String text) {
                runOnUiThread(() -> {
                    WebView wv = activeWebView();
                    if (wv == null || text == null || text.isEmpty()) return;
                    String escaped = text.replace("\\", "\\\\").replace("'", "\\'").replace("\r", "").replace("\n", "");
                    String js = "(function(){"
                        + "function deepActive(doc){"
                        + "  var a=doc.activeElement;"
                        + "  while(a && a.shadowRoot && a.shadowRoot.activeElement){ a=a.shadowRoot.activeElement; }"
                        + "  return a;"
                        + "}"
                        + "function isEditable(e){"
                        + "  if(!e) return false;"
                        + "  if(e.isContentEditable) return true;"
                        + "  var t=(e.tagName||'').toUpperCase();"
                        + "  if(t==='TEXTAREA') return !e.disabled && !e.readOnly;"
                        + "  if(t==='INPUT'){"
                        + "    var ty=(e.type||'text').toLowerCase();"
                        + "    return ['text','search','url','email','tel','password',''].indexOf(ty)>=0 && !e.disabled && !e.readOnly;"
                        + "  }"
                        + "  return false;"
                        + "}"
                        + "var el=deepActive(document);"
                        + "if(!isEditable(el)){"
                        + "  var all=document.querySelectorAll('input,textarea,[contenteditable=\"true\"]');"
                        + "  var best=null;"
                        + "  for(var i=0;i<all.length;i++){"
                        + "    var c=all[i];"
                        + "    if(!isEditable(c)) continue;"
                        + "    var r=c.getBoundingClientRect();"
                        + "    if(r.width<24 || r.height<14) continue;"
                        + "    var hint=((c.type||'')+' '+(c.name||'')+' '+(c.placeholder||'')+' '+(c.getAttribute('aria-label')||'')).toLowerCase();"
                        + "    if(hint.indexOf('search')>=0 || c.name==='q' || c.name==='search_query'){ best=c; break; }"
                        + "    if(!best) best=c;"
                        + "  }"
                        + "  el=best;"
                        + "}"
                        + "if(!el) return 'NO_INPUT';"
                        + "el.focus();"
                        + "if(el.isContentEditable){"
                        + "  el.textContent='" + escaped + "';"
                        + "} else {"
                        + "  var proto=(el.tagName==='TEXTAREA')?window.HTMLTextAreaElement.prototype:window.HTMLInputElement.prototype;"
                        + "  var setter=Object.getOwnPropertyDescriptor(proto,'value');"
                        + "  if(setter && setter.set){ setter.set.call(el,'" + escaped + "'); } else { el.value='" + escaped + "'; }"
                        + "}"
                        + "el.dispatchEvent(new Event('input',{bubbles:true}));"
                        + "el.dispatchEvent(new Event('change',{bubbles:true}));"
                        + "el.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true}));"
                        + "el.dispatchEvent(new KeyboardEvent('keyup',{key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true}));"
                        + "if(el.form){"
                        + "  try{ if(el.form.requestSubmit){ el.form.requestSubmit(); } else { el.form.submit(); } }catch(e){}"
                        + "}"
                        + "return 'OK';"
                        + "})();";

                    wv.evaluateJavascript(js, res -> {
                        if (res != null && res.contains("NO_INPUT")) {
                            // Fallback for YouTube TV / custom virtual keyboards: dispatch real USB-style hardware key events!
                            KeyCharacterMap kcm = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD);
                            KeyEvent[] events = kcm.getEvents(text.toCharArray());
                            if (events != null) {
                                for (KeyEvent ev : events) {
                                    wv.dispatchKeyEvent(ev);
                                }
                            }
                            wv.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER));
                            wv.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER));
                        }
                        showToast("Typed: " + text);
                    });
                });
            }

            @Override
            public void onRemoteAction(String action) {
                runOnUiThread(() -> {
                    if ("home".equals(action)) {
                        openPortalInTab(activeTab());
                    } else if ("reload".equals(action)) {
                        WebView wv = activeWebView();
                        if (wv != null) wv.reload();
                    } else if ("toggleMode".equals(action)) {
                        boolean next = !cursorView.isCursorEnabled();
                        cursorView.setCursorEnabled(next);
                        showToast(next ? "Mouse / Trackpad Mode ON" : "TV Spatial D-Pad ON");
                    }
                });
            }

            @Override
            public void onRemoteVideo(String cmd) {
                runOnUiThread(() -> executeVideoCommand(cmd));
            }

            @Override
            public void onRemoteSeek(float seconds) {
                runOnUiThread(() -> {
                    WebView wv = activeWebView();
                    if (wv == null) return;
                    String js = "(function(){"
                        + "function fv(d){var v=d.querySelector('video');if(v)return v;var ifs=d.querySelectorAll('iframe');"
                        + "for(var i=0;i<ifs.length;i++){try{var iv=fv(ifs[i].contentDocument);if(iv)return iv;}catch(e){}}return null;}"
                        + "var v=fv(document);if(v){v.currentTime=" + seconds + ";}"
                        + "})();";
                    wv.evaluateJavascript(js, null);
                    liveVideoTime = seconds;
                });
            }

            @Override
            public void onRemoteVolume(String cmd) {
                runOnUiThread(() -> {
                    if (audioManager == null) return;
                    if ("up".equals(cmd)) {
                        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI);
                    } else if ("down".equals(cmd)) {
                        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
                    } else if ("mute".equals(cmd)) {
                        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI);
                    }
                });
            }

            @Override
            public void onRemoteZoom(int percent) {
                runOnUiThread(() -> {
                    TabEntry cur = activeTab();
                    if (cur == null || cur.onPortal) return;
                    int clamped = Math.max(80, Math.min(150, percent));
                    cur.zoomPercent = clamped;
                    bookmarksStore.setZoomForUrl(cur.url, clamped);
                    applyZoomToWebView(cur, clamped);
                    showToast("Site Zoom: " + clamped + "% (Saved)");
                });
            }

            @Override
            public void onRemoteCinema() {
                runOnUiThread(() -> {
                    TabEntry cur = activeTab();
                    if (cur == null || cur.onPortal) return;
                    cur.cinemaMode = !cur.cinemaMode;
                    applyCinemaMode(cur, cur.cinemaMode);
                    showToast(cur.cinemaMode ? "Cinema Mode ON" : "Cinema Mode OFF");
                });
            }

            @Override
            public void onRemoteApp(String target) {
                runOnUiThread(() -> {
                    if ("aura".equals(target)) {
                        try {
                            Intent intent = getPackageManager().getLaunchIntentForPackage("com.aura.tv");
                            if (intent != null) {
                                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                startActivity(intent);
                            } else {
                                showToast("aura kpd not found on TV");
                            }
                        } catch (Exception e) {
                            showToast("Unable to open aura kpd");
                        }
                    } else if ("tvhome".equals(target)) {
                        Intent home = new Intent(Intent.ACTION_MAIN);
                        home.addCategory(Intent.CATEGORY_HOME);
                        home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(home);
                    }
                });
            }

            @Override
            public void onRemoteUpdateAdblock() {
                runOnUiThread(() -> showToast("Updating uBlock + HaGeZi lists…"));
                new Thread(() -> {
                    int count = AdBlocker.updateFromGitHub(MainActivity.this);
                    runOnUiThread(() -> {
                        if (count > 0) {
                            showToast("Ad-Blocker Updated: " + count + " domains");
                        } else {
                            showToast("Blocklist update failed (check Wi-Fi)");
                        }
                    });
                }).start();
            }

            @Override
            public void onRemoteToggleShield() {
                runOnUiThread(() -> {
                    boolean next = !bookmarksStore.isAggressiveShield();
                    bookmarksStore.setAggressiveShield(next);
                    updateToolbarBadges();
                    showToast(next ? "Aggressive Anti-Hijack Shield ON" : "Standard Shield Mode");
                });
            }

            @Override
            public void onRemoteViewMode(String mode) {
                runOnUiThread(() -> {
                    TabEntry cur = activeTab();
                    if (cur == null || cur.onPortal) return;
                    bookmarksStore.setViewModeForUrl(cur.url, mode);
                    navigateInTab(cur, cur.url);
                });
            }

            @Override
            public void onRemoteFreeRam() {
                runOnUiThread(() -> {
                    int n = freezeBackgroundTabs(true);
                    showToast("Freed TV RAM · " + n + " tabs frozen · " + getAvailableRamMb() + " MB free");
                });
            }

            @Override
            public void onRemoteTab(String cmd, int index) {
                runOnUiThread(() -> {
                    if ("new".equals(cmd)) {
                        createNewTab(PORTAL_URL, true, false);
                    } else if ("newPrivate".equals(cmd)) {
                        createNewTab(PORTAL_URL, true, true);
                        showToast("Private Tab · DuckDuckGo + Zero History");
                    } else if ("switch".equals(cmd)) {
                        switchToTab(index);
                    } else if ("close".equals(cmd)) {
                        closeTab(index);
                    }
                });
            }

            @Override
            public void onRemoteShred() {
                runOnUiThread(() -> {
                    for (int i = tabs.size() - 1; i >= 0; i--) {
                        if (tabs.get(i).isPrivate) {
                            TabEntry p = tabs.get(i);
                            p.webView.clearCache(true);
                            p.webView.clearHistory();
                            if (tabs.size() > 1) {
                                tabs.remove(i);
                                webContainer.removeView(p.webView);
                                p.webView.destroy();
                            } else {
                                p.isPrivate = false;
                                openPortalInTab(p);
                            }
                        }
                    }
                    CookieManager.getInstance().removeSessionCookies(null);
                    CookieManager.getInstance().flush();
                    if (activeTabIndex >= tabs.size()) activeTabIndex = Math.max(0, tabs.size() - 1);
                    switchToTab(activeTabIndex);
                    showToast("Private Data Shredded & Closed");
                });
            }

            @Override
            public void onRemotePin(String cmd, String url, String title) {
                runOnUiThread(() -> {
                    TabEntry cur = activeTab();
                    if ("remove".equals(cmd)) {
                        bookmarksStore.removePin(url);
                        showToast("Removed pin");
                    } else {
                        String u = (url != null && !url.isEmpty()) ? url : (cur != null ? cur.url : "");
                        String t = (title != null && !title.isEmpty()) ? title : (cur != null ? cur.title : "");
                        if (bookmarksStore.addPin(t, u)) {
                            showToast("Pinned " + t + " to Top Sites");
                        }
                    }
                    if (cur != null && cur.onPortal) {
                        cur.webView.evaluateJavascript("if(window.refreshStatus) window.refreshStatus();", null);
                    }
                });
            }

            @Override
            public void onRemoteSleep(int minutes) {
                runOnUiThread(() -> {
                    handler.removeCallbacks(sleepRunnable);
                    if (minutes <= 0) {
                        sleepEndTimeMs = 0L;
                        showToast("Sleep Timer cancelled");
                    } else {
                        sleepEndTimeMs = System.currentTimeMillis() + (minutes * 60_000L);
                        handler.postDelayed(sleepRunnable, minutes * 60_000L);
                        showToast("Sleep Timer: " + minutes + " min");
                    }
                });
            }
        });
        remoteServer.start();
    }

    private void executeVideoCommand(String cmd) {
        if ("fullscreen".equals(cmd) && customVideoView != null) {
            TabEntry cur = activeTab();
            if (cur != null) cur.webView.getWebChromeClient().onHideCustomView();
            return;
        }
        WebView wv = activeWebView();
        if (wv == null) return;
        if ("nextFeed".equals(cmd) || "prevFeed".equals(cmd)) {
            int dir = "nextFeed".equals(cmd) ? 1 : -1;
            wv.evaluateJavascript(
                "(function(){if(window.__btvSocialStep){window.__btvSocialStep(" + dir + ");}else{window.scrollBy({top:" + (dir * 700) + ",behavior:'smooth'});}})();",
                null
            );
            return;
        }
        String js = "(function(){"
            + "function findVid(doc){"
            + "  var v=doc.querySelector('video'); if(v) return v;"
            + "  var ifs=doc.querySelectorAll('iframe');"
            + "  for(var i=0;i<ifs.length;i++){ try{ var iv=findVid(ifs[i].contentDocument); if(iv) return iv; }catch(e){} }"
            + "  return null;"
            + "}"
            + "var v=findVid(document); if(!v) return 'NO_VID';"
            + "var c='" + cmd + "';"
            + "if(c==='toggle'){ if(v.paused) v.play(); else v.pause(); }"
            + "else if(c==='pause'){ v.pause(); }"
            + "else if(c==='back10'){ v.currentTime=Math.max(0, v.currentTime-10); }"
            + "else if(c==='fwd10'){ v.currentTime=Math.min(v.duration||99999, v.currentTime+10); }"
            + "else if(c==='skipIntro'){ v.currentTime=Math.min(v.duration||99999, v.currentTime+85); }"
            + "else if(c==='mute'){ v.muted=!v.muted; }"
            + "else if(c==='fullscreen'){ if(document.fullscreenElement){ document.exitFullscreen(); } else if(v.requestFullscreen){ v.requestFullscreen(); } else if(v.webkitEnterFullscreen){ v.webkitEnterFullscreen(); } }"
            + "return 'OK';"
            + "})();";
        wv.evaluateJavascript(js, res -> {
            if (res != null && res.contains("NO_VID")) {
                // Cross-origin player fallback (e.g. kwik.cx on AnimePahe): dispatch real HTML5 player keyboard shortcuts!
                View target = (customVideoView != null) ? customVideoView : wv;
                if ("toggle".equals(cmd) || "pause".equals(cmd)) {
                    sendHardwareKey(target, KeyEvent.KEYCODE_SPACE);
                } else if ("back10".equals(cmd)) {
                    sendHardwareKey(target, KeyEvent.KEYCODE_DPAD_LEFT);
                } else if ("fwd10".equals(cmd)) {
                    sendHardwareKey(target, KeyEvent.KEYCODE_DPAD_RIGHT);
                } else if ("skipIntro".equals(cmd)) {
                    for (int i = 0; i < 8; i++) sendHardwareKey(target, KeyEvent.KEYCODE_DPAD_RIGHT);
                } else if ("mute".equals(cmd)) {
                    sendHardwareKey(target, KeyEvent.KEYCODE_M);
                } else if ("fullscreen".equals(cmd)) {
                    sendHardwareKey(target, KeyEvent.KEYCODE_F);
                }
            }
        });
    }

    private void sendHardwareKey(View target, int keyCode) {
        if (target == null) return;
        target.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
        target.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, keyCode));
    }

    private void hideSystemUi() {
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        );
    }

    private void buildBraveControlBar() {
        controlBar = new LinearLayout(this);
        controlBar.setOrientation(LinearLayout.HORIZONTAL);
        controlBar.setGravity(Gravity.CENTER_VERTICAL);
        controlBar.setPadding(dp(14), dp(8), dp(14), dp(8));

        GradientDrawable barBg = new GradientDrawable();
        barBg.setColor(Color.parseColor("#1E2027"));
        barBg.setCornerRadius(dp(12));
        barBg.setStroke(dp(1), Color.parseColor("#2E313D"));
        controlBar.setBackground(barBg);

        controlBar.addView(makeBarButton("Home", v -> openPortalInTab(activeTab())));
        controlBar.addView(makeBarButton("Back", v -> {
            setControlBarVisible(false);
            WebView wv = activeWebView();
            if (wv != null && wv.canGoBack()) wv.goBack();
        }));
        controlBar.addView(makeBarButton("Reload", v -> {
            setControlBarVisible(false);
            WebView wv = activeWebView();
            if (wv != null) wv.reload();
        }));

        urlInput = new EditText(this);
        urlInput.setSingleLine(true);
        urlInput.setHint("Search or enter URL...");
        urlInput.setHintTextColor(Color.parseColor("#9AA0AE"));
        urlInput.setTextColor(Color.WHITE);
        urlInput.setTextSize(13f);
        urlInput.setPadding(dp(12), dp(7), dp(12), dp(7));
        urlInput.setImeOptions(EditorInfo.IME_ACTION_GO);
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(Color.parseColor("#141519"));
        inputBg.setCornerRadius(dp(8));
        inputBg.setStroke(dp(1), Color.parseColor("#2E313D"));
        urlInput.setBackground(inputBg);
        urlInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_SEARCH
                || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                hideKeyboard();
                navigateInTab(activeTab(), urlInput.getText().toString());
                return true;
            }
            return false;
        });
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        inputLp.setMargins(dp(6), 0, dp(6), 0);
        controlBar.addView(urlInput, inputLp);

        controlBar.addView(makeBarButton("Pin", v -> {
            TabEntry cur = activeTab();
            if (cur != null && !cur.onPortal && bookmarksStore.addPin(cur.title, cur.url)) {
                showToast("Pinned " + cur.title + " to Top Sites");
            }
            setControlBarVisible(false);
        }));

        tabBtn = makeBarButton("Tab 1/1", v -> {
            if (tabs.size() > 1) {
                switchToTab((activeTabIndex + 1) % tabs.size());
                showToast("Tab " + (activeTabIndex + 1) + "/" + tabs.size() + ": " + activeTab().title);
            } else {
                createNewTab(PORTAL_URL, true, false);
            }
            setControlBarVisible(false);
        });
        controlBar.addView(tabBtn);

        modeBtn = makeBarButton("Mouse", v -> {
            boolean next = !cursorView.isCursorEnabled();
            cursorView.setCursorEnabled(next);
            setControlBarVisible(false);
            showToast(next ? "Mouse / Trackpad Mode ON" : "TV Spatial D-Pad ON");
        });
        controlBar.addView(modeBtn);

        shieldPill = makeBarButton("Strict: 0", v -> {
            boolean next = !bookmarksStore.isAggressiveShield();
            bookmarksStore.setAggressiveShield(next);
            updateToolbarBadges();
            setControlBarVisible(false);
            showToast(next ? "Aggressive Anti-Hijack Shield ON" : "Standard Shield Mode");
        });
        controlBar.addView(shieldPill);

        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP | Gravity.CENTER_HORIZONTAL
        );
        barLp.setMargins(dp(32), dp(16), dp(32), 0);
        controlBar.setVisibility(View.GONE);
        rootLayout.addView(controlBar, barLp);
    }

    private TextView makeBarButton(String label, View.OnClickListener listener) {
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(12f);
        btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        btn.setPadding(dp(11), dp(7), dp(11), dp(7));
        btn.setFocusable(true);
        btn.setFocusableInTouchMode(false);
        btn.setOnClickListener(listener);
        applyBarBtnStyle(btn, false);
        btn.setOnFocusChangeListener((v, hasFocus) -> applyBarBtnStyle(btn, hasFocus));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(3), 0, dp(3), 0);
        btn.setLayoutParams(lp);
        return btn;
    }

    private void applyBarBtnStyle(TextView btn, boolean focused) {
        TabEntry cur = activeTab();
        boolean priv = (cur != null && cur.isPrivate);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(8));
        if (focused) {
            bg.setColor(Color.parseColor(priv ? "#9B7BFF" : "#FB542B"));
            bg.setStroke(dp(2), Color.WHITE);
        } else {
            bg.setColor(Color.parseColor(priv ? "#2A2240" : "#272A34"));
            bg.setStroke(dp(1), Color.parseColor(priv ? "#3D335B" : "#2E313D"));
        }
        btn.setBackground(bg);
    }

    private void applyToolbarTheme(boolean priv) {
        if (controlBar == null) return;
        GradientDrawable barBg = new GradientDrawable();
        barBg.setColor(Color.parseColor(priv ? "#211B33" : "#1E2027"));
        barBg.setCornerRadius(dp(12));
        barBg.setStroke(dp(1), Color.parseColor(priv ? "#352C4F" : "#2E313D"));
        controlBar.setBackground(barBg);
        if (shieldPill != null) {
            shieldPill.setTextColor(Color.parseColor(priv ? "#9B7BFF" : "#FB542B"));
        }
        if (toastPill != null) {
            GradientDrawable tbg = new GradientDrawable();
            tbg.setColor(Color.parseColor(priv ? "#211B33" : "#1E2027"));
            tbg.setCornerRadius(dp(10));
            tbg.setStroke(dp(1), Color.parseColor(priv ? "#9B7BFF" : "#FB542B"));
            toastPill.setBackground(tbg);
        }
    }

    private void buildToastPill() {
        toastPill = new TextView(this);
        toastPill.setTextColor(Color.WHITE);
        toastPill.setTextSize(12.5f);
        toastPill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        toastPill.setPadding(dp(16), dp(8), dp(16), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#1E2027"));
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), Color.parseColor("#FB542B"));
        toastPill.setBackground(bg);
        toastPill.setVisibility(View.GONE);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL
        );
        lp.bottomMargin = dp(24);
        rootLayout.addView(toastPill, lp);
    }

    private void buildLoadingBar() {
        loadingBar = new View(this);
        loadingBar.setBackgroundColor(Color.parseColor("#FB542B"));
        loadingBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(0, dp(3), Gravity.TOP | Gravity.START);
        rootLayout.addView(loadingBar, lp);
    }

    private void updateLoadingBar(int progress, boolean isPrivate) {
        if (loadingBar == null) return;
        runOnUiThread(() -> {
            if (progress <= 0 || progress >= 100) {
                loadingBar.setVisibility(View.GONE);
                return;
            }
            loadingBar.setBackgroundColor(Color.parseColor(isPrivate ? "#9B7BFF" : "#FB542B"));
            loadingBar.setVisibility(View.VISIBLE);
            int totalW = rootLayout.getWidth();
            if (totalW <= 0) totalW = 1920;
            ViewGroup.LayoutParams lp = loadingBar.getLayoutParams();
            lp.width = Math.max(dp(24), Math.round(totalW * (progress / 100f)));
            loadingBar.setLayoutParams(lp);
            loadingBar.bringToFront();
        });
    }

    private final Runnable hideToastRunnable = () -> toastPill.setVisibility(View.GONE);

    private void showToast(String text) {
        toastPill.removeCallbacks(hideToastRunnable);
        toastPill.setText(text);
        toastPill.setVisibility(View.VISIBLE);
        toastPill.postDelayed(hideToastRunnable, 2400);
    }

    private void updateToolbarBadges() {
        runOnUiThread(() -> {
            if (shieldPill != null) {
                String mode = bookmarksStore.isAggressiveShield() ? "Strict" : "Std";
                shieldPill.setText(mode + ": " + AdBlocker.getBlockedCount());
            }
            if (tabBtn != null) tabBtn.setText("Tab " + (activeTabIndex + 1) + "/" + tabs.size());
            if (modeBtn != null && cursorView != null) {
                modeBtn.setText(cursorView.isCursorEnabled() ? "Mouse" : "D-Pad");
            }
        });
    }

    private void setControlBarVisible(boolean show) {
        barVisible = show;
        controlBar.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            cursorView.clearHolds();
            updateToolbarBadges();
            controlBar.getChildAt(0).requestFocus();
        } else {
            hideKeyboard();
            WebView wv = activeWebView();
            if (wv != null) wv.requestFocus();
        }
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null && getCurrentFocus() != null) {
            imm.hideSoftInputFromWindow(getCurrentFocus().getWindowToken(), 0);
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        int action = event.getAction();
        TabEntry cur = activeTab();
        boolean onPortal = (cur == null || cur.onPortal);

        if (!onPortal && (code == KeyEvent.KEYCODE_INFO || code == KeyEvent.KEYCODE_GUIDE
            || code == KeyEvent.KEYCODE_BOOKMARK || code == KeyEvent.KEYCODE_MENU)) {
            if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                setControlBarVisible(!barVisible);
            }
            return true;
        }

        if (barVisible) {
            if (code == KeyEvent.KEYCODE_BACK && action == KeyEvent.ACTION_UP) {
                setControlBarVisible(false);
                return true;
            }
            if (code == KeyEvent.KEYCODE_BACK) return true;
            return super.dispatchKeyEvent(event);
        }

        if (code == KeyEvent.KEYCODE_BACK) {
            if (action == KeyEvent.ACTION_DOWN) {
                if (!onPortal && event.getRepeatCount() == 4) {
                    backLongPressed = true;
                    setControlBarVisible(true);
                }
                return true;
            } else if (action == KeyEvent.ACTION_UP) {
                if (backLongPressed) {
                    backLongPressed = false;
                    return true;
                }
                if (customVideoView != null && cur != null) {
                    cur.webView.getWebChromeClient().onHideCustomView();
                    return true;
                }
                if (onPortal && cur != null) {
                    cur.webView.evaluateJavascript("if(window.handleBack) window.handleBack();", value -> {
                        if ("\"exit\"".equals(value)) finish();
                    });
                    return true;
                }
                if (cur != null && cur.webView.canGoBack() && !PORTAL_URL.equals(cur.webView.getUrl())) {
                    cur.webView.goBack();
                } else {
                    openPortalInTab(cur);
                }
                return true;
            }
        }

        if (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE && action == KeyEvent.ACTION_DOWN) {
            executeVideoCommand("toggle");
            return true;
        }

        if ((!onPortal || customVideoView != null) && cursorView.isCursorEnabled()) {
            if (cursorView.handleKeyEvent(event)) {
                return true;
            }
        }

        return super.dispatchKeyEvent(event);
    }

    private void applyZoomToWebView(TabEntry entry, int percent) {
        if (entry == null || entry.webView == null) return;
        if (percent == 100) {
            entry.webView.evaluateJavascript("(function(){document.documentElement.style.zoom='';})();", null);
            return;
        }
        float z = percent / 100f;
        entry.webView.evaluateJavascript(
            "(function(){document.documentElement.style.zoom='" + z + "';})();",
            null
        );
    }

    private void applyCinemaMode(TabEntry entry, boolean enable) {
        if (entry == null || entry.webView == null) return;
        String js = enable
            ? "(function(){"
              + "if(document.getElementById('btv-cinema-css')) return;"
              + "var st=document.createElement('style'); st.id='btv-cinema-css';"
              + "st.textContent='html,body{background:#000!important;overflow:hidden!important;} header,nav,footer,aside,.sidebar,.comments,#comments,.ad,.navbar{display:none!important;} video,iframe[src*=\"kwik\"],iframe[src*=\"embed\"],iframe[src*=\"player\"]{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;max-width:100vw!important;max-height:100vh!important;z-index:2147483640!important;background:#000!important;}';"
              + "(document.head||document.documentElement).appendChild(st);"
              + "})();"
            : "(function(){var el=document.getElementById('btv-cinema-css'); if(el) el.remove();})();";
        entry.webView.evaluateJavascript(js, null);
    }

    private boolean isSocialUrl(String url) {
        if (url == null) return false;
        String l = url.toLowerCase();
        return l.contains("tiktok.com")
            || l.contains("instagram.com")
            || l.contains("facebook.com")
            || l.contains("snapchat.com");
    }

    private boolean isAuthUrl(String url) {
        if (url == null) return false;
        String l = url.toLowerCase();
        return l.contains("accounts.google.com")
            || l.contains("accounts.spotify.com")
            || l.contains("appleid.apple.com")
            || l.contains("sso.crunchyroll.com")
            || l.contains("login.live.com")
            || l.contains("facebook.com/login")
            || l.contains("/oauth")
            || l.contains("/signin");
    }

    private String extractRawHost(String url) {
        if (url == null) return "";
        try {
            String h = Uri.parse(url).getHost();
            return h != null ? h.toLowerCase() : "";
        } catch (Exception e) {
            return "";
        }
    }

    private String extractRootDomain(String host) {
        if (host == null || host.isEmpty()) return "";
        String[] parts = host.split("\\.");
        if (parts.length >= 2) {
            return parts[parts.length - 2] + "." + parts[parts.length - 1];
        }
        return host;
    }

    private boolean isTrustedNavHost(String host) {
        return host.contains("google.") || host.contains("duckduckgo.")
            || host.contains("youtube.") || host.contains("youtu.be")
            || host.contains("spotify.") || host.contains("crunchyroll.")
            || host.contains("animepahe") || host.contains("kwik.")
            || host.contains("tiktok.") || host.contains("instagram.")
            || host.contains("facebook.") || host.contains("snapchat.");
    }

    private boolean isSuspiciousRedirect(String url) {
        String l = url.toLowerCase();
        return l.contains("click") || l.contains("redirect") || l.contains("offer")
            || l.contains("track") || l.contains("bet") || l.contains("casino")
            || l.contains("promo") || l.contains(".top/") || l.contains(".xyz/")
            || l.contains(".icu/") || l.contains(".buzz/") || l.contains(".cfd/");
    }

    private String extractShortHost(String url) {
        try {
            String h = Uri.parse(url).getHost();
            if (h != null) return h.startsWith("www.") ? h.substring(4) : h;
        } catch (Exception ignored) {}
        return "Site";
    }

    private int dp(int v) {
        return Math.round(v * density);
    }

    private String loadAssetText(String filename) {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(getAssets().open(filename), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) sb.append(line).append('\n');
        } catch (Exception ignored) {}
        return sb.toString();
    }

    public class BraveTVBridge {
        @JavascriptInterface
        public void openUrl(String url) {
            runOnUiThread(() -> navigateInTab(activeTab(), url));
        }

        @JavascriptInterface
        public int getBlockedCount() {
            return AdBlocker.getBlockedCount();
        }

        @JavascriptInterface
        public int getRuleCount() {
            return AdBlocker.getRuleCount();
        }

        @JavascriptInterface
        public String getPinsJson() {
            return bookmarksStore.getPinsJson();
        }

        @JavascriptInterface
        public String getHistoryJson() {
            return bookmarksStore.getHistoryJson();
        }

        @JavascriptInterface
        public String getRemoteUrl() {
            String ip = (remoteServer != null) ? remoteServer.getLocalIpAddress() : "192.168.100.4";
            return "http://" + ip + ":" + TvRemoteServer.PORT;
        }

        @JavascriptInterface
        public boolean isPrivateTab() {
            TabEntry cur = activeTab();
            return cur != null && cur.isPrivate;
        }

        @JavascriptInterface
        public void exitApp() {
            runOnUiThread(() -> finish());
        }
    }
}

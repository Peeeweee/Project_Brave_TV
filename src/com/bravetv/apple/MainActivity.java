package com.bravetv.apple;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.JsResult;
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
    private static final int MAX_TABS = 4;

    private static final String UA_TV =
        "Mozilla/5.0 (PlayStation; PlayStation 5/2.26) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/13.0 Safari/605.1.15";

    private static final String UA_MAC_DESKTOP =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36";

    private static class TabEntry {
        WebView webView;
        boolean onPortal = true;
        boolean youtubeTvMode = false;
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
    private boolean barVisible = false;

    private String spatialNavJs = "";
    private String tvReactiveJs = "";
    private boolean backLongPressed = false;
    private float density = 2.0f;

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
        spatialNavJs = loadAssetText("spatial_nav.js");
        tvReactiveJs = loadAssetText("tv_reactive.js");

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
        setContentView(rootLayout);

        createNewTab(PORTAL_URL, true);
        startRemoteServer();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacks(sleepRunnable);
        if (remoteServer != null) remoteServer.stop();
        for (TabEntry tab : tabs) {
            if (tab.webView != null) tab.webView.destroy();
        }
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

    private TabEntry createNewTab(String initialUrl, boolean switchToIt) {
        if (tabs.size() >= MAX_TABS) {
            // Recycle oldest non-active tab to protect 2GB TV RAM
            int victim = (activeTabIndex == 0) ? 1 : 0;
            closeTab(victim);
        }

        TabEntry entry = new TabEntry();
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
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setUserAgentString(UA_MAC_DESKTOP);

        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true);

        wv.addJavascriptInterface(new BraveTVBridge(), "BraveTVBridge");

        wv.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (request != null && request.getUrl() != null) {
                    String url = request.getUrl().toString();
                    if (!url.startsWith("file://") && AdBlocker.isAdUrl(url)) {
                        return AdBlocker.createEmptyResponse();
                    }
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request == null || request.getUrl() == null) return false;
                return AdBlocker.isAdUrl(request.getUrl().toString());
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
                    bookmarksStore.recordVisit(entry.title, url);
                    view.evaluateJavascript(AdBlocker.getCosmeticAdBlockJs(), null);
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
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, android.os.Message resultMsg) {
                return false;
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
                cursorView.setCursorEnabled(false);
                setControlBarVisible(false);
                rootLayout.addView(customVideoView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                ));
                hideSystemUi();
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
                if (cur != null && !cur.onPortal && !cur.youtubeTvMode) {
                    cursorView.setCursorEnabled(true);
                }
                hideSystemUi();
            }
        });

        entry.webView = wv;
        tabs.add(entry);
        webContainer.addView(wv, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));

        if (switchToIt) {
            switchToTab(tabs.size() - 1);
        } else {
            wv.setVisibility(View.GONE);
        }

        if (PORTAL_URL.equals(initialUrl)) {
            openPortalInTab(entry);
        } else {
            navigateInTab(entry, initialUrl);
        }
        updateToolbarBadges();
        return entry;
    }

    private void switchToTab(int index) {
        if (index < 0 || index >= tabs.size()) return;
        activeTabIndex = index;
        for (int i = 0; i < tabs.size(); i++) {
            TabEntry t = tabs.get(i);
            boolean active = (i == activeTabIndex);
            t.webView.setVisibility(active ? View.VISIBLE : View.GONE);
            if (active) {
                t.webView.onResume();
                cursorView.attachWebView(t.webView);
                cursorView.setCursorEnabled(!t.onPortal && !t.youtubeTvMode);
                t.webView.requestFocus();
                if (t.onPortal) {
                    t.webView.evaluateJavascript("if(window.refreshStatus) window.refreshStatus();", null);
                }
            } else {
                t.webView.onPause();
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
        webContainer.removeView(removed.webView);
        removed.webView.destroy();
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
        } else {
            url = "https://www.google.com/search?q=" + Uri.encode(input);
        }

        tab.onPortal = false;
        tab.url = url;
        setControlBarVisible(false);

        if (url.contains("youtube.com/tv")) {
            tab.youtubeTvMode = true;
            tab.webView.getSettings().setUserAgentString(UA_TV);
            tab.webView.setInitialScale(Math.round(100f / density));
            if (tab == activeTab()) cursorView.setCursorEnabled(false);
            tab.webView.loadUrl(url);
            showToast("YouTube TV · Native Arrows & OK");
        } else {
            tab.youtubeTvMode = false;
            tab.webView.getSettings().setUserAgentString(UA_MAC_DESKTOP);
            tab.webView.setInitialScale(Math.round(140f / density));
            if (tab == activeTab()) {
                cursorView.setCursorEnabled(true);
                cursorView.centerCursor();
            }
            tab.webView.loadUrl(url);
            showToast("Mouse Mode · Hold Arrows or Use iPhone Trackpad");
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
                    obj.put("cursor", cursorView != null && cursorView.isCursorEnabled());
                    obj.put("portal", cur == null || cur.onPortal);
                    obj.put("currentUrl", cur != null ? cur.url : "");
                    obj.put("currentTitle", cur != null ? cur.title : "Home");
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
                        createNewTab(urlOrQuery, true);
                    } else {
                        navigateInTab(activeTab(), urlOrQuery);
                    }
                });
            }

            @Override
            public void onRemoteText(String text) {
                runOnUiThread(() -> {
                    WebView wv = activeWebView();
                    if (wv == null || text == null) return;
                    String escaped = text.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "");
                    String js = "(function(){"
                        + "var el=document.activeElement;"
                        + "if(!el||(el.tagName!=='INPUT'&&el.tagName!=='TEXTAREA')){"
                        + "  el=document.querySelector('input[type=\"search\"],input[type=\"text\"],input:not([type]),textarea');"
                        + "  if(el) el.focus();"
                        + "}"
                        + "if(el){"
                        + "  var setter=Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype,'value');"
                        + "  if(setter&&setter.set&&el.tagName==='INPUT'){setter.set.call(el,'" + escaped + "');}else{el.value='" + escaped + "';}"
                        + "  el.dispatchEvent(new Event('input',{bubbles:true}));"
                        + "  el.dispatchEvent(new Event('change',{bubbles:true}));"
                        + "  el.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',keyCode:13,which:13,bubbles:true}));"
                        + "}"
                        + "})();";
                    wv.evaluateJavascript(js, null);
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
            public void onRemoteTab(String cmd, int index) {
                runOnUiThread(() -> {
                    if ("new".equals(cmd)) {
                        createNewTab(PORTAL_URL, true);
                    } else if ("switch".equals(cmd)) {
                        switchToTab(index);
                    } else if ("close".equals(cmd)) {
                        closeTab(index);
                    }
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
        WebView wv = activeWebView();
        if (wv == null) return;
        String js = "(function(){"
            + "function findVid(doc){"
            + "  var v=doc.querySelector('video'); if(v) return v;"
            + "  var ifs=doc.querySelectorAll('iframe');"
            + "  for(var i=0;i<ifs.length;i++){ try{ var iv=findVid(ifs[i].contentDocument); if(iv) return iv; }catch(e){} }"
            + "  return null;"
            + "}"
            + "var v=findVid(document); if(!v) return;"
            + "var c='" + cmd + "';"
            + "if(c==='toggle'){ if(v.paused) v.play(); else v.pause(); }"
            + "else if(c==='pause'){ v.pause(); }"
            + "else if(c==='back10'){ v.currentTime=Math.max(0, v.currentTime-10); }"
            + "else if(c==='fwd10'){ v.currentTime=Math.min(v.duration||99999, v.currentTime+10); }"
            + "else if(c==='skipIntro'){ v.currentTime=Math.min(v.duration||99999, v.currentTime+85); }"
            + "else if(c==='mute'){ v.muted=!v.muted; }"
            + "else if(c==='fullscreen'){ if(document.fullscreenElement){ document.exitFullscreen(); } else if(v.requestFullscreen){ v.requestFullscreen(); } else if(v.webkitEnterFullscreen){ v.webkitEnterFullscreen(); } }"
            + "})();";
        wv.evaluateJavascript(js, null);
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
                createNewTab(PORTAL_URL, true);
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

        shieldPill = new TextView(this);
        shieldPill.setText("0 blocked");
        shieldPill.setTextColor(Color.parseColor("#FB542B"));
        shieldPill.setTextSize(11.5f);
        shieldPill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        shieldPill.setPadding(dp(10), dp(6), dp(10), dp(6));
        GradientDrawable shieldBg = new GradientDrawable();
        shieldBg.setColor(Color.parseColor("#141519"));
        shieldBg.setCornerRadius(dp(8));
        shieldBg.setStroke(dp(1), Color.parseColor("#2E313D"));
        shieldPill.setBackground(shieldBg);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        spLp.setMargins(dp(4), 0, 0, 0);
        controlBar.addView(shieldPill, spLp);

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
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(8));
        if (focused) {
            bg.setColor(Color.parseColor("#FB542B"));
            bg.setStroke(dp(2), Color.WHITE);
        } else {
            bg.setColor(Color.parseColor("#272A34"));
            bg.setStroke(dp(1), Color.parseColor("#2E313D"));
        }
        btn.setBackground(bg);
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

    private final Runnable hideToastRunnable = () -> toastPill.setVisibility(View.GONE);

    private void showToast(String text) {
        toastPill.removeCallbacks(hideToastRunnable);
        toastPill.setText(text);
        toastPill.setVisibility(View.VISIBLE);
        toastPill.postDelayed(hideToastRunnable, 2400);
    }

    private void updateToolbarBadges() {
        runOnUiThread(() -> {
            if (shieldPill != null) shieldPill.setText(AdBlocker.getBlockedCount() + " blocked");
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

        if (!onPortal && cursorView.isCursorEnabled()) {
            if (cursorView.handleKeyEvent(event)) {
                return true;
            }
        }

        return super.dispatchKeyEvent(event);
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
        public void exitApp() {
            runOnUiThread(() -> finish());
        }
    }
}

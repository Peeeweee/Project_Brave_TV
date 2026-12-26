package com.bravetv.apple;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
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

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {
    private static final String PORTAL_URL = "file:///android_asset/portal.html";

    // Modern YouTube TV User-Agent (avoids deprecation banner & unlocks full 1080p TV UI)
    private static final String UA_TV =
        "Mozilla/5.0 (PlayStation; PlayStation 5/2.26) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/13.0 Safari/605.1.15";

    // macOS Desktop User-Agent -> Spotify, Crunchyroll, Google load clean Mac desktop layouts!
    private static final String UA_MAC_DESKTOP =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36";

    private String spatialNavJs = "";
    private String tvReactiveJs = "";
    private boolean backLongPressed = false;
    private TvRemoteServer remoteServer;

    private FrameLayout rootLayout;
    private WebView webView;
    private SmoothCursorView cursorView;

    // Fullscreen HTML5 video container
    private View customVideoView;
    private WebChromeClient.CustomViewCallback customViewCallback;

    // Sleek Apple macOS Floating Control Bar (shown ONLY on MENU press)
    private LinearLayout controlBar;
    private EditText urlInput;
    private TextView shieldPill;
    private TextView modeBtn;
    private TextView toastPill;
    private boolean barVisible = false;

    private boolean isOnPortal = true;
    private boolean isYouTubeTvMode = false;
    private float density = 2.0f;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        density = getResources().getDisplayMetrics().density;
        spatialNavJs = loadAssetText("spatial_nav.js");
        tvReactiveJs = loadAssetText("tv_reactive.js");

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        hideSystemUi();

        rootLayout = new FrameLayout(this);
        rootLayout.setBackgroundColor(Color.parseColor("#090B10"));

        // 1. Native Fullscreen Chromium 159 WebView
        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor("#090B10"));
        webView.setFocusable(true);
        webView.setFocusableInTouchMode(true);
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null);

        WebSettings s = webView.getSettings();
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
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);

        webView.addJavascriptInterface(new BraveTVBridge(), "BraveTVBridge");

        webView.setWebViewClient(new WebViewClient() {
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
                String url = request.getUrl().toString();
                if (AdBlocker.isAdUrl(url)) return true; // Block ad popups
                return false;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (url == null) return;
                if (url.startsWith("file:///android_asset/portal.html")) {
                    isOnPortal = true;
                    isYouTubeTvMode = false;
                    cursorView.setCursorEnabled(false);
                } else {
                    isOnPortal = false;
                    // Inject lightweight cosmetic ad-blocker & YouTube auto-skip
                    view.evaluateJavascript(AdBlocker.getCosmeticAdBlockJs(), null);
                    if (isYouTubeTvMode) {
                        // Force 1920x1080 exact centered viewport for YouTube TV (zero crop/cutoff!)
                        view.evaluateJavascript(
                            "(function(){var vp=document.querySelector('meta[name=\"viewport\"]');if(!vp){vp=document.createElement('meta');vp.name='viewport';(document.head||document.documentElement).appendChild(vp);}vp.content='width=1920,initial-scale=1.0';document.documentElement.style.overflow='hidden';})();",
                            null
                        );
                    } else if (!cursorView.isCursorEnabled()) {
                        // Only inject spatial navigation when user explicitly switches to D-Pad Snap Mode
                        // (avoids DOM scanning lag on heavy streaming sites like animepahe.ch!)
                        if (!spatialNavJs.isEmpty()) view.evaluateJavascript(spatialNavJs, null);
                        if (!tvReactiveJs.isEmpty()) view.evaluateJavascript(tvReactiveJs, null);
                    }
                    updateShieldCounter();
                    if (urlInput != null && !urlInput.hasFocus()) {
                        urlInput.setText(url);
                    }
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, android.os.Message resultMsg) {
                // Block popups & popunder ad windows on streaming sites (e.g. animepahe)
                return false;
            }

            @Override
            public boolean onJsAlert(WebView view, String url, String message, android.webkit.JsResult result) {
                if (result != null) result.cancel();
                return true;
            }

            @Override
            public boolean onJsConfirm(WebView view, String url, String message, android.webkit.JsResult result) {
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
                if (!isOnPortal && !isYouTubeTvMode) {
                    cursorView.setCursorEnabled(true);
                }
                hideSystemUi();
            }
        });

        rootLayout.addView(webView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));

        // 2. Native 60fps Hold-to-Glide iPadOS Cursor Overlay
        cursorView = new SmoothCursorView(this);
        cursorView.attachWebView(webView);
        rootLayout.addView(cursorView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));

        // 3. Apple macOS Floating Control Bar (Hidden until MENU is pressed)
        buildMacControlBar();

        // 4. Auto-fading Liquid Glass Toast Pill
        buildToastPill();

        setContentView(rootLayout);
        startRemoteServer();
        openPortal();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (remoteServer != null) remoteServer.stop();
    }

    private void startRemoteServer() {
        remoteServer = new TvRemoteServer(this, new TvRemoteServer.Listener() {
            @Override
            public String getStatusJson() {
                return "{\"blocked\":" + AdBlocker.getBlockedCount()
                    + ",\"cursor\":" + (cursorView != null && cursorView.isCursorEnabled())
                    + ",\"portal\":" + isOnPortal + "}";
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
            public void onRemoteOpenUrl(String urlOrQuery) {
                runOnUiThread(() -> navigateSmart(urlOrQuery));
            }

            @Override
            public void onRemoteText(String text) {
                runOnUiThread(() -> {
                    if (webView == null || text == null) return;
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
                    webView.evaluateJavascript(js, null);
                });
            }

            @Override
            public void onRemoteAction(String action) {
                runOnUiThread(() -> {
                    if ("home".equals(action)) {
                        openPortal();
                    } else if ("reload".equals(action)) {
                        if (webView != null) webView.reload();
                    } else if ("toggleMode".equals(action)) {
                        boolean next = !cursorView.isCursorEnabled();
                        cursorView.setCursorEnabled(next);
                        showToast(next ? "Trackpad / Cursor Mode ON" : "TV Spatial D-Pad ON");
                    }
                });
            }
        });
        remoteServer.start();
    }

    private void hideSystemUi() {
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        );
    }

    private void buildMacControlBar() {
        controlBar = new LinearLayout(this);
        controlBar.setOrientation(LinearLayout.HORIZONTAL);
        controlBar.setGravity(Gravity.CENTER_VERTICAL);
        int padH = dp(14);
        int padV = dp(8);
        controlBar.setPadding(padH, padV, padH, padV);

        GradientDrawable barBg = new GradientDrawable();
        barBg.setColor(Color.parseColor("#1E2027"));
        barBg.setCornerRadius(dp(12));
        barBg.setStroke(dp(1), Color.parseColor("#2E313D"));
        controlBar.setBackground(barBg);

        controlBar.addView(makeBarButton("Home", v -> {
            setControlBarVisible(false);
            openPortal();
        }));
        controlBar.addView(makeBarButton("Back", v -> {
            setControlBarVisible(false);
            if (webView.canGoBack()) webView.goBack();
        }));
        controlBar.addView(makeBarButton("Reload", v -> {
            setControlBarVisible(false);
            webView.reload();
        }));

        urlInput = new EditText(this);
        urlInput.setSingleLine(true);
        urlInput.setHint("Search Google or enter URL...");
        urlInput.setHintTextColor(Color.argb(130, 235, 240, 250));
        urlInput.setTextColor(Color.WHITE);
        urlInput.setTextSize(13f);
        urlInput.setPadding(dp(14), dp(7), dp(14), dp(7));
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
                setControlBarVisible(false);
                navigateSmart(urlInput.getText().toString());
                return true;
            }
            return false;
        });
        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        inputLp.setMargins(dp(8), 0, dp(8), 0);
        controlBar.addView(urlInput, inputLp);

        modeBtn = makeBarButton("TV D-Pad: ON", v -> {
            boolean next = !cursorView.isCursorEnabled();
            cursorView.setCursorEnabled(next);
            modeBtn.setText(next ? "Glide Cursor" : "TV D-Pad: ON");
            setControlBarVisible(false);
            showToast(next ? "60fps Glide Cursor ON · Hold Arrows" : "TV Spatial D-Pad ON · Snap Cards with Arrows");
        });
        controlBar.addView(modeBtn);

        shieldPill = new TextView(this);
        shieldPill.setText("Shields: 0");
        shieldPill.setTextColor(Color.parseColor("#FB542B"));
        shieldPill.setTextSize(11.5f);
        shieldPill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        shieldPill.setPadding(dp(12), dp(6), dp(12), dp(6));
        GradientDrawable shieldBg = new GradientDrawable();
        shieldBg.setColor(Color.parseColor("#141519"));
        shieldBg.setCornerRadius(dp(8));
        shieldBg.setStroke(dp(1), Color.parseColor("#2E313D"));
        shieldPill.setBackground(shieldBg);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        spLp.setMargins(dp(6), 0, 0, 0);
        controlBar.addView(shieldPill, spLp);

        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP | Gravity.CENTER_HORIZONTAL
        );
        barLp.setMargins(dp(36), dp(18), dp(36), 0);
        controlBar.setVisibility(View.GONE);
        rootLayout.addView(controlBar, barLp);
    }

    private TextView makeBarButton(String label, View.OnClickListener listener) {
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(12.5f);
        btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        btn.setPadding(dp(13), dp(7), dp(13), dp(7));
        btn.setFocusable(true);
        btn.setFocusableInTouchMode(false);
        btn.setOnClickListener(listener);

        applyBarBtnStyle(btn, false);
        btn.setOnFocusChangeListener((v, hasFocus) -> applyBarBtnStyle(btn, hasFocus));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(dp(4), 0, dp(4), 0);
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
        toastPill.setPadding(dp(18), dp(9), dp(18), dp(9));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(225, 20, 24, 32));
        bg.setCornerRadius(dp(22));
        bg.setStroke(dp(1), Color.argb(65, 255, 255, 255));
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
        toastPill.postDelayed(hideToastRunnable, 2600);
    }

    private void updateShieldCounter() {
        runOnUiThread(() -> {
            if (shieldPill != null) {
                shieldPill.setText("Shields: " + AdBlocker.getBlockedCount());
            }
        });
    }

    private void setControlBarVisible(boolean show) {
        barVisible = show;
        controlBar.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            cursorView.clearHolds();
            updateShieldCounter();
            modeBtn.setText(cursorView.isCursorEnabled() ? "Glide Cursor" : "TV D-Pad: ON");
            controlBar.getChildAt(0).requestFocus();
        } else {
            hideKeyboard();
            webView.requestFocus();
        }
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null && getCurrentFocus() != null) {
            imm.hideSoftInputFromWindow(getCurrentFocus().getWindowToken(), 0);
        }
    }

    private void openPortal() {
        isOnPortal = true;
        isYouTubeTvMode = false;
        setControlBarVisible(false);
        cursorView.setCursorEnabled(false);
        webView.getSettings().setUserAgentString(UA_MAC_DESKTOP);
        webView.setInitialScale(0);
        webView.loadUrl(PORTAL_URL);
        webView.requestFocus();
    }

    private void navigateSmart(String raw) {
        if (raw == null || raw.trim().isEmpty()) return;
        String input = raw.trim();
        String url;
        boolean looksLikeUrl = input.startsWith("http://") || input.startsWith("https://")
            || input.matches("^[a-zA-Z0-9-]+(\\.[a-zA-Z]{2,})+.*");
        if (looksLikeUrl) {
            url = (input.startsWith("http://") || input.startsWith("https://")) ? input : ("https://" + input);
        } else {
            url = "https://www.google.com/search?q=" + android.net.Uri.encode(input);
        }

        isOnPortal = false;
        setControlBarVisible(false);

        // YouTube -> Native 1080p Centered YouTube TV UI (D-Pad native, NO cursor needed!)
        if (url.contains("youtube.com/tv")) {
            isYouTubeTvMode = true;
            webView.getSettings().setUserAgentString(UA_TV);
            // 1920px physical / (2.0 density * 0.50 scale) = exact 1920x1080 centered viewport!
            webView.setInitialScale(Math.round(100f / density));
            cursorView.setCursorEnabled(false);
            webView.loadUrl(url);
            showToast("YouTube TV · Native Arrows & OK · Hold BACK for Bar");
        } else {
            // Desktop & Streaming sites (Spotify, Crunchyroll, AnimePahe, Google):
            // Centered ~1366px Mac Desktop + TV Bro-grade 60fps MouseEmulator (real :hover, real clicks, zero DOM lag!)
            isYouTubeTvMode = false;
            webView.getSettings().setUserAgentString(UA_MAC_DESKTOP);
            webView.setInitialScale(Math.round(140f / density));
            cursorView.setCursorEnabled(true);
            cursorView.centerCursor();
            webView.loadUrl(url);
            showToast("Mouse Mode · Hold Arrows or Use iPhone Trackpad");
        }
        webView.requestFocus();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        int action = event.getAction();

        // INFO, GUIDE, BOOKMARK, or MENU toggles the Apple macOS Floating Control Bar when browsing
        if (!isOnPortal && (code == KeyEvent.KEYCODE_INFO || code == KeyEvent.KEYCODE_GUIDE
            || code == KeyEvent.KEYCODE_BOOKMARK || code == KeyEvent.KEYCODE_MENU)) {
            if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                setControlBarVisible(!barVisible);
            }
            return true;
        }

        // If macOS Control Bar is open, let native D-pad navigate the bar cleanly
        if (barVisible) {
            if (code == KeyEvent.KEYCODE_BACK && action == KeyEvent.ACTION_UP) {
                setControlBarVisible(false);
                return true;
            }
            if (code == KeyEvent.KEYCODE_BACK) return true;
            return super.dispatchKeyEvent(event);
        }

        // Handle BACK: Quick press = Go Back / Portal; Long-Press BACK = Open Apple Control Bar!
        if (code == KeyEvent.KEYCODE_BACK) {
            if (action == KeyEvent.ACTION_DOWN) {
                if (!isOnPortal && event.getRepeatCount() == 4) {
                    backLongPressed = true;
                    setControlBarVisible(true);
                }
                return true;
            } else if (action == KeyEvent.ACTION_UP) {
                if (backLongPressed) {
                    backLongPressed = false;
                    return true;
                }
                if (customVideoView != null) {
                    webView.getWebChromeClient().onHideCustomView();
                    return true;
                }
                if (isOnPortal) {
                    webView.evaluateJavascript("if(window.handleBack) window.handleBack();", value -> {
                        if ("\"exit\"".equals(value)) finish();
                    });
                    return true;
                }
                if (webView.canGoBack() && !PORTAL_URL.equals(webView.getUrl())) {
                    webView.goBack();
                } else {
                    openPortal();
                }
                return true;
            }
        }

        // Route D-pad / OK to our 60fps Hold-to-Glide cursor when active on desktop sites
        if (!isOnPortal && cursorView.isCursorEnabled()) {
            if (cursorView.handleKeyEvent(event)) {
                return true;
            }
        }

        return super.dispatchKeyEvent(event);
    }

    private int dp(int v) {
        return Math.round(v * density);
    }

    private String loadAssetText(String filename) {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(getAssets().open(filename), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
        } catch (Exception ignored) {}
        return sb.toString();
    }

    public class BraveTVBridge {
        @JavascriptInterface
        public void openUrl(String url) {
            runOnUiThread(() -> navigateSmart(url));
        }

        @JavascriptInterface
        public int getBlockedCount() {
            return AdBlocker.getBlockedCount();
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

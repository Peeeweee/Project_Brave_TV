package com.bravetv.apple;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.WebView;

/**
 * Native 60fps Hold-to-Glide iPadOS-style Cursor Overlay.
 * Hold any arrow key to glide smoothly with zero repeated clicking!
 * Auto-scrolls at screen edges and auto-hides during video playback.
 */
public class SmoothCursorView extends View {
    private static final float BASE_SPEED_DP = 240f;   // Gentle precision start (dp/sec)
    private static final float MAX_SPEED_DP = 760f;    // Fast couch glide (dp/sec)
    private static final float ACCEL_TIME_SEC = 0.35f; // Ramp to full speed in 0.35s
    private static final long IDLE_HIDE_MS = 4500L;    // Auto-hide over videos

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private WebView targetWebView;
    private float density = 2.0f;
    private float cursorX = 960f;
    private float cursorY = 540f;
    private float radiusPx = 22f;

    private boolean enabled = false;
    private boolean cursorVisible = false;
    private boolean clicked = false;

    private boolean holdUp = false;
    private boolean holdDown = false;
    private boolean holdLeft = false;
    private boolean holdRight = false;

    private long holdStartTime = 0L;
    private long lastFrameTime = 0L;
    private boolean animating = false;

    private final Runnable hideRunnable = () -> {
        if (!isHoldingAny()) {
            cursorVisible = false;
            invalidate();
        }
    };

    private final Runnable frameRunnable = new Runnable() {
        @Override
        public void run() {
            if (!enabled || !isHoldingAny()) {
                animating = false;
                scheduleIdleHide();
                return;
            }

            long now = SystemClock.uptimeMillis();
            float dt = Math.min((now - lastFrameTime) / 1000f, 0.05f);
            lastFrameTime = now;

            float heldSec = (now - holdStartTime) / 1000f;
            float t = Math.min(heldSec / ACCEL_TIME_SEC, 1.0f);
            // Smooth cubic ease-out ramp
            float ease = 1f - (1f - t) * (1f - t);
            float speedPx = (BASE_SPEED_DP + (MAX_SPEED_DP - BASE_SPEED_DP) * ease) * density;
            float delta = speedPx * dt;

            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) {
                postOnAnimation(this);
                return;
            }

            float dx = 0f;
            float dy = 0f;
            if (holdLeft) dx -= delta;
            if (holdRight) dx += delta;
            if (holdUp) dy -= delta;
            if (holdDown) dy += delta;

            // Normalize diagonal speed
            if (dx != 0f && dy != 0f) {
                dx *= 0.7071f;
                dy *= 0.7071f;
            }

            float margin = 12f * density;
            float nextX = cursorX + dx;
            float nextY = cursorY + dy;

            // Smooth 60fps edge auto-scroll when pushing top or bottom
            if (targetWebView != null) {
                if (holdDown && cursorY >= h - (42f * density)) {
                    targetWebView.scrollBy(0, Math.round(delta * 0.9f));
                } else if (holdUp && cursorY <= (42f * density)) {
                    targetWebView.scrollBy(0, -Math.round(delta * 0.9f));
                }
            }

            cursorX = Math.max(margin, Math.min(w - margin, nextX));
            cursorY = Math.max(margin, Math.min(h - margin, nextY));

            cursorVisible = true;
            invalidate();

            // Dispatch gentle hover move so web hover menus highlight smoothly!
            if (targetWebView != null) {
                MotionEvent hover = MotionEvent.obtain(now, now, MotionEvent.ACTION_HOVER_MOVE, cursorX, cursorY, 0);
                targetWebView.dispatchGenericMotionEvent(hover);
                hover.recycle();
            }

            postOnAnimation(this);
        }
    };

    public SmoothCursorView(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        radiusPx = 12f * density;

        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(Color.argb(195, 255, 255, 255));

        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(2.2f * density);
        ringPaint.setColor(Color.argb(245, 255, 255, 255));

        shadowPaint.setStyle(Paint.Style.STROKE);
        shadowPaint.setStrokeWidth(4.5f * density);
        shadowPaint.setColor(Color.argb(175, 14, 18, 26));

        setClickable(false);
        setFocusable(false);
    }

    public void attachWebView(WebView webView) {
        this.targetWebView = webView;
    }

    public void setCursorEnabled(boolean on) {
        this.enabled = on;
        clearHolds();
        if (on) {
            if (getWidth() > 0 && getHeight() > 0 && (cursorX <= 0 || cursorY <= 0)) {
                cursorX = getWidth() / 2f;
                cursorY = getHeight() / 2f;
            }
            cursorVisible = true;
            scheduleIdleHide();
        } else {
            cursorVisible = false;
            removeCallbacks(hideRunnable);
        }
        invalidate();
    }

    public boolean isCursorEnabled() {
        return enabled;
    }

    public void centerCursor() {
        if (getWidth() > 0 && getHeight() > 0) {
            cursorX = getWidth() / 2f;
            cursorY = getHeight() / 2f;
            invalidate();
        }
    }

    public void clearHolds() {
        holdUp = holdDown = holdLeft = holdRight = false;
        animating = false;
    }

    /** Direct smooth movement from iPhone / Laptop Wi-Fi trackpad */
    public void moveByRemote(float dx, float dy) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        enabled = true;
        cursorVisible = true;
        removeCallbacks(hideRunnable);

        float margin = 10f * density;
        cursorX = Math.max(margin, Math.min(w - margin, cursorX + dx));
        cursorY = Math.max(margin, Math.min(h - margin, cursorY + dy));
        invalidate();

        if (targetWebView != null) {
            long now = SystemClock.uptimeMillis();
            MotionEvent hover = MotionEvent.obtain(now, now, MotionEvent.ACTION_HOVER_MOVE, cursorX, cursorY, 0);
            targetWebView.dispatchGenericMotionEvent(hover);
            hover.recycle();
        }
        scheduleIdleHide();
    }

    /** Direct tap from iPhone / Laptop Wi-Fi trackpad */
    public void tapByRemote() {
        if (!enabled) {
            enabled = true;
            cursorVisible = true;
        }
        performNativeClick();
    }

    private boolean isHoldingAny() {
        return holdUp || holdDown || holdLeft || holdRight;
    }

    private void scheduleIdleHide() {
        removeCallbacks(hideRunnable);
        postDelayed(hideRunnable, IDLE_HIDE_MS);
    }

    public boolean handleKeyEvent(KeyEvent event) {
        if (!enabled) return false;

        int code = event.getKeyCode();
        int action = event.getAction();

        if (code == KeyEvent.KEYCODE_DPAD_UP
            || code == KeyEvent.KEYCODE_DPAD_DOWN
            || code == KeyEvent.KEYCODE_DPAD_LEFT
            || code == KeyEvent.KEYCODE_DPAD_RIGHT) {

            boolean down = (action == KeyEvent.ACTION_DOWN);
            boolean wasHolding = isHoldingAny();

            if (code == KeyEvent.KEYCODE_DPAD_UP) holdUp = down;
            if (code == KeyEvent.KEYCODE_DPAD_DOWN) holdDown = down;
            if (code == KeyEvent.KEYCODE_DPAD_LEFT) holdLeft = down;
            if (code == KeyEvent.KEYCODE_DPAD_RIGHT) holdRight = down;

            if (down) {
                removeCallbacks(hideRunnable);
                cursorVisible = true;
                if (!wasHolding) {
                    holdStartTime = SystemClock.uptimeMillis();
                    lastFrameTime = holdStartTime;
                    // Instant crisp micro-nudge on initial press so even quick taps feel responsive
                    nudgeOnce(code);
                }
                if (!animating) {
                    animating = true;
                    postOnAnimation(frameRunnable);
                }
            } else if (!isHoldingAny()) {
                scheduleIdleHide();
            }
            return true;
        }

        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
            if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                performNativeClick();
            }
            return true;
        }

        // Fast page scroll with CH+ / CH- or FF / REW
        if (code == KeyEvent.KEYCODE_CHANNEL_UP || code == KeyEvent.KEYCODE_PAGE_UP || code == KeyEvent.KEYCODE_MEDIA_REWIND) {
            if (action == KeyEvent.ACTION_DOWN && targetWebView != null) {
                targetWebView.scrollBy(0, -Math.round(getHeight() * 0.45f));
            }
            return true;
        }
        if (code == KeyEvent.KEYCODE_CHANNEL_DOWN || code == KeyEvent.KEYCODE_PAGE_DOWN || code == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) {
            if (action == KeyEvent.ACTION_DOWN && targetWebView != null) {
                targetWebView.scrollBy(0, Math.round(getHeight() * 0.45f));
            }
            return true;
        }

        return false;
    }

    private void nudgeOnce(int keyCode) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float step = 10f * density;
        float margin = 12f * density;
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP) cursorY = Math.max(margin, cursorY - step);
        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) cursorY = Math.min(h - margin, cursorY + step);
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) cursorX = Math.max(margin, cursorX - step);
        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) cursorX = Math.min(w - margin, cursorX + step);
        invalidate();
    }

    private void performNativeClick() {
        if (targetWebView == null) return;
        cursorVisible = true;
        clicked = true;
        invalidate();
        postDelayed(() -> {
            clicked = false;
            invalidate();
        }, 140);
        scheduleIdleHide();

        long downTime = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, cursorX, cursorY, 0);
        MotionEvent up = MotionEvent.obtain(downTime, downTime + 35, MotionEvent.ACTION_UP, cursorX, cursorY, 0);
        targetWebView.dispatchTouchEvent(down);
        targetWebView.dispatchTouchEvent(up);
        down.recycle();
        up.recycle();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0) {
            cursorX = w / 2f;
            cursorY = h / 2f;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!enabled || !cursorVisible) return;

        float r = clicked ? (radiusPx * 0.78f) : radiusPx;
        fillPaint.setColor(clicked ? Color.argb(235, 10, 132, 255) : Color.argb(190, 255, 255, 255));

        canvas.drawCircle(cursorX, cursorY, r + (1.2f * density), shadowPaint);
        canvas.drawCircle(cursorX, cursorY, r, fillPaint);
        canvas.drawCircle(cursorX, cursorY, r, ringPaint);
    }
}

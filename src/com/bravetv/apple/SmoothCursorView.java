package com.bravetv.apple;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.WebView;

/**
 * TV Bro-inspired 60fps Hold-to-Glide Cursor & Chromium 137+ MouseEmulator.
 *
 * Dispatches real InputDevice.SOURCE_MOUSE + TOOL_TYPE_MOUSE events:
 * - ACTION_HOVER_MOVE -> triggers real CSS :hover menus & anime episode play overlays
 * - ACTION_DOWN + ACTION_BUTTON_PRESS / ACTION_BUTTON_RELEASE + ACTION_UP -> real desktop clicks
 *   (works inside video player iframes and streaming players)
 * - ACTION_SCROLL (AXIS_VSCROLL) -> real mouse wheel scrolling inside nested containers
 */
public class SmoothCursorView extends View {
    private static final float BASE_SPEED_DP = 250f;
    private static final float MAX_SPEED_DP = 820f;
    private static final float ACCEL_TIME_SEC = 0.32f;
    private static final long IDLE_HIDE_MS = 4500L;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private View targetView;
    private float density = 2.0f;
    private float cursorX = 960f;
    private float cursorY = 540f;
    private float radiusPx = 22f;

    private boolean enabled = false;
    private boolean cursorVisible = false;
    private boolean clicked = false;
    private boolean privateTheme = false;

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
            dispatchMouseEvent(MotionEvent.ACTION_HOVER_EXIT, 0, 0f, false);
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

            if (dx != 0f && dy != 0f) {
                dx *= 0.7071f;
                dy *= 0.7071f;
            }

            float margin = 12f * density;
            float nextX = cursorX + dx;
            float nextY = cursorY + dy;

            // Smooth mouse-wheel scroll when pushing top or bottom edge
            if (holdDown && cursorY >= h - (42f * density)) {
                scrollByWheel(delta * 0.85f);
            } else if (holdUp && cursorY <= (42f * density)) {
                scrollByWheel(-delta * 0.85f);
            }

            cursorX = Math.max(margin, Math.min(w - margin, nextX));
            cursorY = Math.max(margin, Math.min(h - margin, nextY));

            cursorVisible = true;
            invalidate();
            dispatchHover();

            postOnAnimation(this);
        }
    };

    public SmoothCursorView(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        radiusPx = 11f * density;

        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(Color.argb(200, 255, 255, 255));

        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(2.2f * density);
        ringPaint.setColor(Color.argb(250, 251, 84, 43)); // Crisp Brave Orange ring

        shadowPaint.setStyle(Paint.Style.STROKE);
        shadowPaint.setStrokeWidth(4.5f * density);
        shadowPaint.setColor(Color.argb(180, 14, 16, 22));

        setClickable(false);
        setFocusable(false);
    }

    public void attachTargetView(View view) {
        this.targetView = view;
    }

    public void setPrivateTheme(boolean isPrivate) {
        this.privateTheme = isPrivate;
        ringPaint.setColor(isPrivate ? Color.argb(250, 155, 123, 255) : Color.argb(250, 251, 84, 43));
        invalidate();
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
        dispatchHover();
        scheduleIdleHide();
    }

    /** Direct click from iPhone / Laptop Wi-Fi trackpad */
    public void tapByRemote() {
        if (!enabled) {
            enabled = true;
            cursorVisible = true;
        }
        performMouseClick();
    }

    /** Real mouse wheel scroll (works on outer page AND nested scrollable panels) */
    public void scrollByWheel(float dyPixels) {
        if (targetView == null) return;
        // Negative AXIS_VSCROLL scrolls down; scale ~64px per wheel tick
        float vScroll = -dyPixels / (64f * density);
        dispatchMouseEvent(MotionEvent.ACTION_SCROLL, 0, vScroll, false);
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
                performMouseClick();
            }
            return true;
        }

        if (code == KeyEvent.KEYCODE_CHANNEL_UP || code == KeyEvent.KEYCODE_PAGE_UP || code == KeyEvent.KEYCODE_MEDIA_REWIND) {
            if (action == KeyEvent.ACTION_DOWN) scrollByWheel(-getHeight() * 0.45f);
            return true;
        }
        if (code == KeyEvent.KEYCODE_CHANNEL_DOWN || code == KeyEvent.KEYCODE_PAGE_DOWN || code == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) {
            if (action == KeyEvent.ACTION_DOWN) scrollByWheel(getHeight() * 0.45f);
            return true;
        }

        return false;
    }

    private void nudgeOnce(int keyCode) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        float step = 12f * density;
        float margin = 12f * density;
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP) cursorY = Math.max(margin, cursorY - step);
        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) cursorY = Math.min(h - margin, cursorY + step);
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) cursorX = Math.max(margin, cursorX - step);
        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) cursorX = Math.min(w - margin, cursorX + step);
        invalidate();
        dispatchHover();
    }

    private void dispatchHover() {
        dispatchMouseEvent(MotionEvent.ACTION_HOVER_MOVE, 0, 0f, false);
    }

    /**
     * Exact TV Bro MouseEmulator click sequence for Chromium 137+:
     * 1. ACTION_DOWN (touch path, SOURCE_MOUSE, BUTTON_PRIMARY)
     * 2. ACTION_BUTTON_PRESS (generic motion path, SOURCE_MOUSE, BUTTON_PRIMARY)
     * 3. ACTION_BUTTON_RELEASE (generic motion path, SOURCE_MOUSE, BUTTON_PRIMARY)
     * 4. ACTION_UP (touch path, SOURCE_MOUSE, 0)
     */
    private void performMouseClick() {
        if (targetView == null) return;
        cursorVisible = true;
        clicked = true;
        invalidate();
        postDelayed(() -> {
            clicked = false;
            invalidate();
        }, 140);
        scheduleIdleHide();

        long downTime = SystemClock.uptimeMillis();
        dispatchMouseEventWithDownTime(downTime, MotionEvent.ACTION_DOWN, MotionEvent.BUTTON_PRIMARY, 0f, true);
        dispatchMouseEventWithDownTime(downTime, MotionEvent.ACTION_BUTTON_PRESS, MotionEvent.BUTTON_PRIMARY, 0f, false);
        dispatchMouseEventWithDownTime(downTime, MotionEvent.ACTION_BUTTON_RELEASE, MotionEvent.BUTTON_PRIMARY, 0f, false);
        dispatchMouseEventWithDownTime(downTime, MotionEvent.ACTION_UP, 0, 0f, true);
    }

    private void dispatchMouseEvent(int action, int buttonState, float vScroll, boolean touchPath) {
        dispatchMouseEventWithDownTime(SystemClock.uptimeMillis(), action, buttonState, vScroll, touchPath);
    }

    private void dispatchMouseEventWithDownTime(long downTime, int action, int buttonState, float vScroll, boolean touchPath) {
        if (targetView == null) return;
        long eventTime = SystemClock.uptimeMillis();

        MotionEvent.PointerProperties prop = new MotionEvent.PointerProperties();
        prop.id = 0;
        prop.toolType = MotionEvent.TOOL_TYPE_MOUSE;

        MotionEvent.PointerCoords coord = new MotionEvent.PointerCoords();
        coord.x = cursorX;
        coord.y = cursorY;
        coord.pressure = (buttonState != 0) ? 1f : 0f;
        coord.size = 1f;
        if (vScroll != 0f) {
            coord.setAxisValue(MotionEvent.AXIS_VSCROLL, vScroll);
        }

        MotionEvent ev = MotionEvent.obtain(
            touchPath ? downTime : eventTime,
            eventTime,
            action,
            1,
            new MotionEvent.PointerProperties[] { prop },
            new MotionEvent.PointerCoords[] { coord },
            0,
            buttonState,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_MOUSE,
            0
        );
        try {
            if (touchPath) {
                targetView.dispatchTouchEvent(ev);
            } else {
                targetView.dispatchGenericMotionEvent(ev);
            }
        } finally {
            ev.recycle();
        }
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
        int clickColor = privateTheme ? Color.argb(240, 155, 123, 255) : Color.argb(240, 251, 84, 43);
        fillPaint.setColor(clicked ? clickColor : Color.argb(195, 255, 255, 255));

        canvas.drawCircle(cursorX, cursorY, r + (1.2f * density), shadowPaint);
        canvas.drawCircle(cursorX, cursorY, r, fillPaint);
        canvas.drawCircle(cursorX, cursorY, r, ringPaint);
    }
}

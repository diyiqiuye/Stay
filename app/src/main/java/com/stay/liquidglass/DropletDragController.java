package com.stay.liquidglass;

import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

import java.lang.ref.WeakReference;

final class DropletDragController implements LiquidGlassHostLayout.DragHandler {

    private static final float PRESSED_SCALE = 78f / 56f;

    private static final float FOCUS_SCALE = 1.2f;
    private static final float STRETCH_LIMIT = 0.2f;

    private static final float SETTLE_FRACTION = 0.025f;

    private static final float PILL_GROWTH_DP = 8f;

    private WeakReference<View> mPillRef = new WeakReference<>(null);
    private WeakReference<View> mHostRef = new WeakReference<>(null);
    private final WeakReference<View> mDropletRef;
    private WeakReference<ViewGroup> mTabRowRef;
    private final int mTouchSlop;
    private final float mDensity;
    private final boolean mNight;
    private final Spring mValue;
    private final Spring mVelocity;
    private final Spring mPress;
    private final Spring mScaleX;
    private final Spring mScaleY;

    private float mDownX;
    private float mDownY;
    private float mDragStartValue;
    private boolean mDragging;
    private boolean mReleasePending;

    private long mLastFrameNs;
    private boolean mFrameScheduled;

    private final int[] mPos = new int[2];

    private long mLastSampleMs;
    private float mLastSampleValue;

    void setPill(View pill) {
        mPillRef = new WeakReference<>(pill);
    }

    void setHost(View host) {
        mHostRef = new WeakReference<>(host);
    }

    DropletDragController(View droplet, ViewGroup tabRow, float density, boolean night) {
        mDropletRef = new WeakReference<>(droplet);
        mTabRowRef = new WeakReference<>(tabRow);
        mTouchSlop = ViewConfiguration.get(droplet.getContext()).getScaledTouchSlop();
        mDensity = density;
        mNight = night;

        float visibility = 0.001f;
        mValue = new Spring(1f, 1000f, visibility, 0f);
        mVelocity = new Spring(0.5f, 300f, visibility * 10f, 0f);
        mPress = new Spring(1f, 1000f, 0.001f, 0f);
        mScaleX = new Spring(0.6f, 250f, 0.001f, 1f);
        mScaleY = new Spring(0.7f, 250f, 0.001f, 1f);
    }

    void setTabRow(ViewGroup tabRow) {
        mTabRowRef = new WeakReference<>(tabRow);
        mDragging = false;
        mReleasePending = false;
        mLastSampleMs = 0L;
        mLastFrameNs = 0L;
        float max = tabCount(tabRow) - 1f;
        mValue.snapTo(clamp(mValue.value(), 0f, max));
        mVelocity.snapTo(0f);
        mPress.snapTo(0f);
        mScaleX.snapTo(1f);
        mScaleY.snapTo(1f);
        apply();
    }

    void animateToIndex(int index, boolean immediate) {
        if (mDragging) {
            return;
        }
        ViewGroup tabRow = mTabRowRef.get();
        float target = clamp(index, 0f, tabCount(tabRow) - 1f);

        if (!immediate && Math.abs(mValue.target() - target) < 0.01f) {
            return;
        }
        if (immediate) {
            mValue.snapTo(target);
            mVelocity.snapTo(0f);
            mPress.snapTo(0f);
            mScaleX.snapTo(1f);
            mScaleY.snapTo(1f);
            apply();
            return;
        }
        press();
        mValue.animateTo(target);
        mVelocity.animateTo(0f);
        mReleasePending = true;
        schedule();
    }

    @Override
    public boolean onIntercept(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                mDownX = ev.getX();
                mDownY = ev.getY();
                mDragging = false;
                boolean over = overDroplet(ev);
                if (over) {
                    press();
                    schedule();
                }
                return false;
            }
            case MotionEvent.ACTION_MOVE: {
                if (mDragging) {
                    return true;
                }
                View droplet = mDropletRef.get();
                if (droplet == null || droplet.getVisibility() != View.VISIBLE) {
                    return false;
                }
                float dx = ev.getX() - mDownX;
                float dy = ev.getY() - mDownY;
                if (Math.abs(dx) > mTouchSlop && Math.abs(dx) > Math.abs(dy)) {
                    mDragging = true;
                    mDragStartValue = mValue.target();
                    press();
                    schedule();
                    return true;
                }
                return false;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                release();
                return false;
            default:
                return false;
        }
    }

    @Override
    public boolean onTouch(MotionEvent ev) {
        ViewGroup tabRow = mTabRowRef.get();
        if (!mDragging || tabRow == null) {
            return false;
        }
        int tabCount = tabCount(tabRow);
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_MOVE: {
                float tabWidth = tabWidth(tabRow);
                if (tabWidth > 0f) {
                    float v = mDragStartValue + (ev.getX() - mDownX) / tabWidth;
                    mValue.animateTo(clamp(v, 0f, tabCount - 1f));
                    schedule();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {

                int index = Math.round(clamp(mValue.target(), 0f, tabCount - 1f));
                mValue.animateTo(index);
                mVelocity.animateTo(0f);
                mDragging = false;
                release();
                View tab = TabBarBridge.tabAt(tabRow, index);
                if (tab != null && !tab.isSelected()) {
                    tab.performClick();
                }
                return true;
            }
            default:
                return true;
        }
    }

    private boolean overDroplet(MotionEvent ev) {
        View droplet = mDropletRef.get();
        if (droplet == null || droplet.getVisibility() != View.VISIBLE) {
            return false;
        }

        float x = ev.getX();
        float left = droplet.getLeft() + droplet.getTranslationX();
        ViewGroup.LayoutParams lp = droplet.getLayoutParams();
        float width = lp != null && lp.width > 0 ? lp.width : droplet.getWidth();
        return x >= left && x <= left + width;
    }

    private void press() {
        mLastSampleMs = 0L;
        mPress.animateTo(1f);
        mScaleX.animateTo(PRESSED_SCALE);
        mScaleY.animateTo(PRESSED_SCALE);
    }

    private void release() {

        mReleasePending = true;
        schedule();
    }

    private void maybeFinishRelease() {
        if (!mReleasePending || mDragging) {
            return;
        }
        float threshold = Math.max((tabCount(mTabRowRef.get()) - 1f)
                * SETTLE_FRACTION, 0.001f);
        if (Math.abs(mValue.value() - mValue.target()) > threshold) {
            return;
        }
        mReleasePending = false;
        mPress.animateTo(0f);
        mScaleX.animateTo(1f);
        mScaleY.animateTo(1f);
    }

    private void schedule() {
        if (mFrameScheduled) {
            return;
        }
        mFrameScheduled = true;
        mLastFrameNs = 0L;
        Choreographer.getInstance().postFrameCallback(this::onFrame);
    }

    private void onFrame(long frameNs) {
        mFrameScheduled = false;
        float dt = mLastFrameNs == 0L ? 1f / 60f : (frameNs - mLastFrameNs) / 1e9f;
        mLastFrameNs = frameNs;

        boolean running = mValue.update(dt);
        sampleVelocity();
        running |= mVelocity.update(dt);
        running |= mPress.update(dt);
        running |= mScaleX.update(dt);
        running |= mScaleY.update(dt);

        apply();
        maybeFinishRelease();

        running |= mPress.isRunning() || mScaleX.isRunning() || mScaleY.isRunning()
                || mValue.isRunning() || mVelocity.isRunning();

        if (running || mReleasePending || mDragging) {
            mFrameScheduled = true;
            Choreographer.getInstance().postFrameCallback(this::onFrame);
        }
    }

    private void sampleVelocity() {
        long now = android.os.SystemClock.uptimeMillis();
        if (mLastSampleMs == 0L) {
            mLastSampleMs = now;
            mLastSampleValue = mValue.value();
            return;
        }
        float dtMs = now - mLastSampleMs;
        if (dtMs < 8f) {
            return;
        }
        float perSecond = (mValue.value() - mLastSampleValue) * 1000f / dtMs;
        mVelocity.animateTo(perSecond
                / Math.max(1f, tabCount(mTabRowRef.get()) - 1f));
        mLastSampleMs = now;
        mLastSampleValue = mValue.value();
    }

    private void apply() {
        View droplet = mDropletRef.get();
        ViewGroup tabRow = mTabRowRef.get();
        if (droplet == null || tabRow == null || TabBarBridge.tabCount(tabRow) == 0) {
            return;
        }
        float tabWidth = tabWidth(tabRow);
        if (tabWidth <= 0f) {
            return;
        }

        View first = TabBarBridge.tabAt(tabRow, 0);
        if (first == null) {
            return;
        }
        ViewGroup.LayoutParams lp = droplet.getLayoutParams();
        float dropletW = lp != null && lp.width > 0 ? lp.width : droplet.getWidth();
        float originX = originInHost(tabRow, first, dropletW);
        droplet.setTranslationX(originX + mValue.value() * tabWidth);

        float v = mVelocity.value() / 10f;
        float along = clamp(v * 0.75f, -STRETCH_LIMIT, STRETCH_LIMIT);
        float across = clamp(v * 0.25f, -STRETCH_LIMIT, STRETCH_LIMIT);
        droplet.setScaleX(mScaleX.value() / (1f - along));
        droplet.setScaleY(mScaleY.value() * (1f - across));

        float p = mPress.value();
        if (droplet instanceof DropletPanel) {
            DropletPanel panel = (DropletPanel) droplet;
            panel.setProgress(p);

            panel.refresh();
        }

        View pill = mPillRef.get();
        if (pill != null && pill.getWidth() > 0) {
            float grow = 1f + (PILL_GROWTH_DP * mDensity / pill.getWidth()) * p;
            View host = mHostRef.get();
            View grown = host != null ? host : pill;
            grown.setScaleX(grow);
            grown.setScaleY(grow);
            if (grown != pill && pill.getScaleX() != 1f) {
                pill.setScaleX(1f);
                pill.setScaleY(1f);
            }
            if (pill instanceof LiquidGlassPanel) {

                float centre = droplet.getLeft() + droplet.getTranslationX()
                        + dropletW * 0.5f - pill.getLeft();
                ((LiquidGlassPanel) pill).setInteraction(p, centre);
            }
        }
        applyFocusZoom(tabRow, p);
    }

    private void applyFocusZoom(ViewGroup tabRow, float p) {
        for (int i = 0; i < tabRow.getChildCount(); i++) {
            View tab = tabRow.getChildAt(i);
            if (tab.getScaleX() != 1f) {
                tab.setScaleX(1f);
                tab.setScaleY(1f);
            }
        }
    }

    private float originInHost(ViewGroup tabRow, View first, float dropletW) {
        float centre = (first.getWidth() - dropletW) * 0.5f;
        View host = mHostRef.get();
        if (host instanceof ViewGroup
                && ViewGeom.positionIn(tabRow, host, mPos)) {
            return mPos[0] + first.getLeft() + centre
                    - ((ViewGroup) host).getPaddingLeft();
        }
        return tabRow.getLeft() + first.getLeft() + centre;
    }

    private static float tabWidth(ViewGroup tabRow) {
        if (tabRow == null || TabBarBridge.tabCount(tabRow) == 0) {
            return 0f;
        }
        View first = TabBarBridge.tabAt(tabRow, 0);
        return first == null ? 0f : first.getWidth();
    }

    private static int tabCount(ViewGroup tabRow) {
        return Math.max(1, TabBarBridge.tabCount(tabRow));
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}

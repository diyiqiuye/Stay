package com.stay.liquidglass;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

final class ClockThrottle {

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final long mIntervalMs;
    private final Runnable mAction;
    private final Runnable mRun = this::run;
    private long mLastRunMs;
    private boolean mPending;

    ClockThrottle(long intervalMs, Runnable action) {
        mIntervalMs = intervalMs;
        mAction = action;
    }

    void request() {
        if (mPending) {
            return;
        }
        mPending = true;
        long wait = mLastRunMs + mIntervalMs - SystemClock.uptimeMillis();
        mHandler.postDelayed(mRun, Math.max(0L, wait));
    }

    void cancel() {
        mHandler.removeCallbacks(mRun);
        mPending = false;
    }

    private void run() {
        mPending = false;
        mLastRunMs = SystemClock.uptimeMillis();
        mAction.run();
    }
}

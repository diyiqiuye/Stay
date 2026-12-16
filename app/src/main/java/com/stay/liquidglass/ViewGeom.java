package com.stay.liquidglass;

import android.view.View;
import android.view.ViewParent;

final class ViewGeom {

    private static final int[] sAnchor = new int[2];

    private ViewGeom() {
    }

    static boolean unscaledScreenPos(View v, int[] out) {
        float x = 0f;
        float y = 0f;
        View cur = v;

        while (cur.getParent() instanceof View) {
            View parent = (View) cur.getParent();
            x += cur.getLeft() + cur.getTranslationX() - parent.getScrollX();
            y += cur.getTop() + cur.getTranslationY() - parent.getScrollY();
            cur = parent;
        }
        cur.getLocationOnScreen(sAnchor);
        out[0] = Math.round(sAnchor[0] + x);
        out[1] = Math.round(sAnchor[1] + y);
        return true;
    }

    static boolean positionIn(View v, View ancestor, int[] out) {
        if (v == null || ancestor == null) {
            return false;
        }
        float x = 0f;
        float y = 0f;
        View cur = v;
        while (cur != null && cur != ancestor) {
            x += cur.getLeft();
            y += cur.getTop();
            ViewParent p = cur.getParent();
            cur = p instanceof View ? (View) p : null;
        }
        if (cur != ancestor) {
            return false;
        }
        out[0] = Math.round(x);
        out[1] = Math.round(y);
        return true;
    }

    static float cumulativeScale(View v) {
        float s = 1f;
        View cur = v;
        while (cur != null) {
            s *= Math.abs(cur.getScaleX());
            ViewParent parent = cur.getParent();
            cur = parent instanceof View ? (View) parent : null;
        }
        return s < 0.01f ? 1f : s;
    }
}

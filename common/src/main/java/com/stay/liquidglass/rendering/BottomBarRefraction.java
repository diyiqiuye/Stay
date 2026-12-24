package com.stay.liquidglass.rendering;

public final class BottomBarRefraction {
    private BottomBarRefraction() {}

    public static float depthPx(float requestedPx, float heightPx, float density) {
        return Math.max(.5f, Math.min(requestedPx, heightPx * .5f - density));
    }
}

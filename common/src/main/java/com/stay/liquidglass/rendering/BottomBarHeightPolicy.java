package com.stay.liquidglass.rendering;

public final class BottomBarHeightPolicy {
    private BottomBarHeightPolicy() {}

    public static int glasmioHeightPx(float heightDp, float screenDensity) {
        return Math.max(1, Math.round(heightDp * screenDensity));
    }

    public static int heightPx(float heightDp, float screenDensity) {
        return Math.max(1, (int) Math.rint(heightDp * screenDensity * (497f / 520f)));
    }
}

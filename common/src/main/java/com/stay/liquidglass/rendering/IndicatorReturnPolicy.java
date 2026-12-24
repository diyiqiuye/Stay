package com.stay.liquidglass.rendering;

public final class IndicatorReturnPolicy {
    private IndicatorReturnPolicy() {}
    public static float mix(float release, boolean touching, boolean returning, boolean ready) {
        if (touching || !returning || !ready) return 0f;
        return Math.max(0f, Math.min(1f, release));
    }
}

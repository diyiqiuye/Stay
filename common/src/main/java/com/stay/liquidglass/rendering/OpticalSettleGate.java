package com.stay.liquidglass.rendering;

public final class OpticalSettleGate {
    private boolean wasAnimating;
    public boolean shouldRender(boolean animating, boolean dirty) {
        boolean settled = wasAnimating && !animating;
        wasAnimating = animating;
        return animating || dirty || settled;
    }
    public void reset() { wasAnimating = false; }
}

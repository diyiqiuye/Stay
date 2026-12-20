package com.stay.liquidglass;

import android.content.Context;
import android.content.SharedPreferences;

final class GlassConfig {

    private static final String PREFS = "wx_liquid_glass_cfg";

    static volatile int barOffsetDp = 12;

    private GlassConfig() {
    }

    static void load(Context ctx) {
        try {
            SharedPreferences p = ctx.getSharedPreferences(PREFS, 0);
            barOffsetDp = p.getInt("barOffsetDp", barOffsetDp);
        } catch (Throwable t) {
            LiquidGlassModule.logErr("config load failed", t);
        }
    }
}

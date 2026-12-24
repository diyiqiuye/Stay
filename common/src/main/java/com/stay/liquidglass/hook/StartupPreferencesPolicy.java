package com.stay.liquidglass.hook;

final class StartupPreferencesPolicy {
    static boolean usable(boolean hasRevision, long revision, boolean hasGlobalGlassDecision) {
        return hasRevision && revision >= 0L && hasGlobalGlassDecision;
    }
}

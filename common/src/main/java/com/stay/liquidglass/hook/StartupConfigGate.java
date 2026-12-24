package com.stay.liquidglass.hook;

final class StartupConfigGate {
    private boolean resolved;
    private boolean enabled;

    synchronized boolean resolve(Boolean value) {
        if (value == null || resolved) return false;
        enabled = value;
        resolved = true;
        return true;
    }

    synchronized boolean isResolved() { return resolved; }
    synchronized boolean isEnabled() { return resolved && enabled; }
}

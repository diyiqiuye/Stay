package com.stay.liquidglass.hook;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

final class CommittedConfigStore<T> {
    private final ConcurrentHashMap<String, T> values = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> revisions = new ConcurrentHashMap<>();

    T get(String key) { return values.get(key); }
    boolean hasVerifiedRevision(String key) { return revisions.getOrDefault(key, -1L) >= 0L; }

    synchronized void accept(String key, T value) { values.put(key, value); }

    synchronized boolean acceptVersioned(String key, T value, long revision) {
        long previous = revisions.getOrDefault(key, -1L);
        if (revision < previous) return false;
        revisions.put(key, revision);
        values.put(key, value);
        return true;
    }

    T resolve(String key, Supplier<T> fallback) {
        T committed = get(key);
        if (committed != null) return committed;
        T polled = fallback.get();
        committed = get(key);
        return committed != null ? committed : polled;
    }
}

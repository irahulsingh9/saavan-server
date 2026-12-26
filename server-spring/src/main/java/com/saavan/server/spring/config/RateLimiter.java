package com.saavan.server.spring.config;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public class RateLimiter {
    private final int maxRequests;
    private final long windowMs;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

    public RateLimiter(int maxRequests, long windowMs) {
        this.maxRequests = maxRequests;
        this.windowMs = windowMs;
    }

    public boolean allow(String key) {
        long now = System.currentTimeMillis();
        Window w = windows.computeIfAbsent(key, k -> new Window(now));
        synchronized (w) {
            if (now - w.start > windowMs) {
                w.start = now;
                w.count.set(0);
            }
            if (w.count.get() >= maxRequests) return false;
            w.count.incrementAndGet();
            return true;
        }
    }

    private static class Window {
        volatile long start;
        final AtomicInteger count = new AtomicInteger(0);
        Window(long s) { start = s; }
    }
}

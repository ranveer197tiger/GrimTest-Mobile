package com.grimtest.mobile.core.math;

/** Thread safe arrival statistics; fed from the network thread, read on the client thread. */
public final class PacketStats {
    private long in;
    private long out;
    private long lastIn;
    private long maxGap;
    private long stalls;

    public synchronized void inbound(long nowMs) {
        if (lastIn != 0) {
            long gap = nowMs - lastIn;
            maxGap = Math.max(maxGap, gap);
            if (gap > 1500) stalls++;
        }
        lastIn = nowMs;
        in++;
    }

    public synchronized void outbound() {
        out++;
    }

    public synchronized Snapshot drain() {
        Snapshot s = new Snapshot(in, out, maxGap, stalls);
        in = 0;
        out = 0;
        maxGap = 0;
        stalls = 0;
        return s;
    }

    public record Snapshot(long inbound, long outbound, long maxGapMs, long stalls) {
    }
}

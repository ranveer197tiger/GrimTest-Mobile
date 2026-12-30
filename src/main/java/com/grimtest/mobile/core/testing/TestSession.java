package com.grimtest.mobile.core.testing;

import java.util.UUID;

/** Tracks what the server bridge told us and the single test that is currently running. */
public final class TestSession {
    private boolean bridge;
    private boolean authorized;
    private boolean grim;
    private boolean hook;
    private boolean exempt;
    private boolean proven;
    private TestRecord running;
    private long deadline;

    public void welcome(boolean authorized, boolean grim, boolean hook, boolean exempt) {
        bridge = true;
        this.authorized = authorized;
        this.grim = grim;
        this.hook = hook;
        this.exempt = exempt;
    }

    public void reset() {
        bridge = false;
        authorized = false;
        grim = false;
        hook = false;
        exempt = false;
        proven = false;
        running = null;
    }

    public boolean bridge() {
        return bridge;
    }

    public boolean authorized() {
        return authorized;
    }

    public boolean grim() {
        return grim;
    }

    public boolean pipelineProven() {
        return proven;
    }

    public TestRecord running() {
        return running;
    }

    public TestRecord begin(String scenario, Expectation expectation, long now, long windowMs) {
        if (running != null) return null;
        TestRecord r = new TestRecord();
        r.id = UUID.randomUUID().toString().substring(0, 8);
        r.scenario = scenario;
        r.expectation = expectation;
        r.startedAt = now;
        running = r;
        deadline = now + windowMs;
        return r;
    }

    public void violation(Violation v) {
        proven = true;
        if (running != null) running.violations.add(v);
    }

    public void observed(String testId, boolean sawAction, boolean isExempt) {
        exempt = isExempt;
        if (running != null && running.id.equals(testId)) running.serverConfirmed = sawAction;
    }

    public boolean windowOver(long now) {
        return running != null && now >= deadline;
    }

    /** Judges and returns the running test, or null when none is running. */
    public TestRecord finish(long now) {
        TestRecord r = running;
        if (r == null) return null;
        running = null;
        r.endedAt = now;
        r.bridgeConnected = bridge;
        r.grimPresent = grim;
        r.hookActive = hook;
        r.exempt = exempt;
        r.pipelineProven = proven;
        VerdictEngine.judge(r);
        return r;
    }
}

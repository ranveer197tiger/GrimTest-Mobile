package com.grimtest.mobile.core.testing;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One test run. Plain fields so it can be written to and read from JSON. */
public final class TestRecord {
    public String id;
    public String scenario;
    public Expectation expectation;
    public long startedAt;
    public long endedAt;
    public boolean executed;
    public boolean serverConfirmed;
    public boolean bridgeConnected;
    public boolean grimPresent;
    public boolean hookActive;
    public boolean pipelineProven;
    public boolean exempt;
    public List<Violation> violations = new ArrayList<>();
    public Map<String, String> observations = new LinkedHashMap<>();
    public Verdict verdict = Verdict.NOT_EXECUTED;
    public String reason = "";

    public boolean violationObserved() {
        return !violations.isEmpty();
    }
}

package com.grimtest.mobile.core.testing;

/**
 * Decides a result. The central rule: silence from the anti-cheat is never, by itself, a pass.
 */
public final class VerdictEngine {
    private VerdictEngine() {
    }

    public static void judge(TestRecord r) {
        if (!r.executed) {
            set(r, Verdict.NOT_EXECUTED, "The test action was not performed");
        } else if (r.expectation == Expectation.OBSERVE_ONLY) {
            set(r, Verdict.INCONCLUSIVE, "Observation only; no pass criteria");
        } else if (!r.bridgeConnected) {
            set(r, Verdict.INCONCLUSIVE, "No GrimTest server plugin connected");
        } else if (!r.grimPresent) {
            set(r, Verdict.INCONCLUSIVE, "GrimAC is not running on the server");
        } else if (r.exempt) {
            set(r, Verdict.INCONCLUSIVE, "Player is exempt from GrimAC checks");
        } else if (r.expectation == Expectation.EXPECT_VIOLATION) {
            if (r.violationObserved()) set(r, Verdict.PASSED, "GrimAC flagged the invalid action");
            else if (!r.serverConfirmed) set(r, Verdict.INCONCLUSIVE, "Server did not confirm it received the action");
            else if (!r.hookActive) set(r, Verdict.INCONCLUSIVE, "Violation hook is not active on the server");
            else set(r, Verdict.FAILED, "Server received the invalid action but GrimAC reported nothing");
        } else {
            if (r.violationObserved()) set(r, Verdict.FAILED, "Legitimate action was flagged (possible false positive)");
            else if (!r.serverConfirmed) set(r, Verdict.INCONCLUSIVE, "Server did not confirm it received the action");
            else if (!r.pipelineProven) set(r, Verdict.INCONCLUSIVE,
                    "No violation seen, but detection is unproven this session; run a positive control first");
            else set(r, Verdict.PASSED, "Action confirmed, detection proven, no violation");
        }
    }

    private static void set(TestRecord r, Verdict v, String reason) {
        r.verdict = v;
        r.reason = reason;
    }
}

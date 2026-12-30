package com.grimtest.mobile.core.testing;

public enum Expectation {
    /** Positive control: a deliberately invalid action that GrimAC should flag. */
    EXPECT_VIOLATION,
    /** Legitimate behaviour that must not be flagged. */
    EXPECT_CLEAN,
    /** Records data only; never passes or fails. */
    OBSERVE_ONLY
}

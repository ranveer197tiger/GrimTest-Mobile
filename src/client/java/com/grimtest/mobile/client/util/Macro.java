package com.grimtest.mobile.client.util;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** A list of tick-delayed steps. A step returning false aborts the macro. */
public final class Macro {
    record Step(int delay, int timeout, BooleanSupplier ready, BooleanSupplier action) {
    }

    final List<Step> steps = new ArrayList<>();
    Runnable cleanup = () -> { };

    public Macro then(int delayTicks, BooleanSupplier action) {
        steps.add(new Step(Math.max(0, delayTicks), 0, () -> true, action));
        return this;
    }

    public Macro now(BooleanSupplier action) {
        return then(0, action);
    }

    public Macro when(BooleanSupplier ready, int timeoutTicks, BooleanSupplier action) {
        steps.add(new Step(0, timeoutTicks, ready, action));
        return this;
    }

    /** Runs when the macro ends for any reason. */
    public Macro cleanup(Runnable r) {
        Runnable previous = cleanup;
        cleanup = () -> {
            previous.run();
            r.run();
        };
        return this;
    }
}

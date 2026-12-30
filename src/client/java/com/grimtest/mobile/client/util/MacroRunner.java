package com.grimtest.mobile.client.util;

import com.grimtest.mobile.core.Module;

/**
 * Runs one macro at a time, which stops repeat activations and modules fighting over the hotbar.
 * The hotbar slot is restored when the macro ends, succeeds or not.
 */
public final class MacroRunner {
    private Macro current;
    private Module owner;
    private int index;
    private int waited;
    private int startSlot;

    public boolean busy() {
        return current != null;
    }

    public boolean start(Module module, Macro macro) {
        if (current != null || !Game.ready()) return false;
        current = macro;
        owner = module;
        index = 0;
        waited = 0;
        startSlot = Game.slot();
        tick();
        return true;
    }

    public void tick() {
        if (current == null) return;
        if (!Game.ready() || Game.screenOpen()) {
            finish();
            return;
        }
        try {
            while (current != null && index < current.steps.size()) {
                Macro.Step step = current.steps.get(index);
                if (waited < step.delay() || !step.ready().getAsBoolean()) {
                    if (waited++ > step.delay() + step.timeout()) finish();
                    return;
                }
                waited = 0;
                index++;
                if (!step.action().getAsBoolean()) finish();
            }
            finish();
        } catch (RuntimeException e) {
            Module failed = owner;
            finish();
            if (failed != null) failed.recordError(e);
        }
    }

    public void abortOwnedBy(Module module) {
        if (owner == module) finish();
    }

    public void finish() {
        Macro done = current;
        if (done == null) return;
        current = null;
        owner = null;
        if (Game.ready()) Game.slot(startSlot);
        done.cleanup.run();
    }
}

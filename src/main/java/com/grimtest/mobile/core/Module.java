package com.grimtest.mobile.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Base of every module. Holds no Minecraft types so the framework can be unit tested. */
public class Module {
    public static final int NO_KEY = -1;

    /** How a module does its job; shown in the GUI so nothing is overstated. */
    public enum Status {
        FULL("Active"), SIMULATION("Simulation only"), DIAGNOSTIC("Diagnostic only");

        public final String title;

        Status(String title) {
            this.title = title;
        }
    }

    public final String id;
    public final String name;
    public final Category category;
    public final String description;
    private final List<Setting<?>> settings = new ArrayList<>();
    private boolean enabled;
    private int key = NO_KEY;
    private boolean locked;
    private boolean macro;
    private boolean defaultOn;
    private Status status = Status.FULL;
    private String lastError;
    private int errors;
    private Runnable listener = () -> { };

    public Module(String id, String name, Category category, String description) {
        this.id = id;
        this.name = name;
        this.category = category;
        this.description = description;
    }

    protected final <S extends Setting<?>> S add(S setting) {
        for (Setting<?> s : settings) {
            if (s.id.equals(setting.id)) throw new IllegalStateException("Duplicate setting " + id + "." + setting.id);
        }
        setting.setListener(() -> listener.run());
        settings.add(setting);
        return setting;
    }

    /** Module only runs in an authorized test environment. */
    protected final void testEnvironmentOnly() {
        locked = true;
    }

    /** The keybind fires {@link #onTrigger()} instead of toggling the module. */
    protected final void macro(int defaultKey) {
        macro = true;
        key = defaultKey;
    }

    protected final void status(Status s) {
        status = s;
    }

    protected final void enabledByDefault() {
        defaultOn = true;
    }

    public boolean defaultEnabled() {
        return defaultOn;
    }

    public List<Setting<?>> settings() {
        return Collections.unmodifiableList(settings);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean on) {
        if (on == enabled) return;
        enabled = on;
        if (on) {
            errors = 0;
            lastError = null;
        }
        try {
            if (on) onEnable();
            else onDisable();
        } catch (RuntimeException | LinkageError e) {
            recordError(e);
            enabled = false;
        }
        listener.run();
    }

    /** Records a failure; a module that keeps failing is switched off. */
    public void recordError(Throwable t) {
        lastError = t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage());
        if (++errors >= 3 && enabled) setEnabled(false);
    }

    public String lastError() {
        return lastError;
    }

    public int key() {
        return key;
    }

    public void setKey(int newKey) {
        if (newKey == key) return;
        key = newKey;
        listener.run();
    }

    public boolean requiresTestEnvironment() {
        return locked;
    }

    public boolean isMacro() {
        return macro;
    }

    public Status status() {
        return status;
    }

    void setListener(Runnable r) {
        listener = r;
    }

    public void onEnable() {
    }

    public void onDisable() {
    }

    public void onTick() {
    }

    public void onTrigger() {
    }
}

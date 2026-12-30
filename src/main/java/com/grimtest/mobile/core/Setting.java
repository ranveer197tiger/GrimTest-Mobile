package com.grimtest.mobile.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.Arrays;
import java.util.Locale;

/** A persisted module option. Invalid values read from disk are ignored, never thrown. */
public abstract class Setting<T> {
    public final String id;
    public final String label;
    private final T def;
    protected T value;
    private Runnable listener = () -> { };

    protected Setting(String id, String label, T def) {
        this.id = id;
        this.label = label;
        this.def = def;
        this.value = def;
    }

    public T get() {
        return value;
    }

    public void set(T next) {
        T clean = sanitize(next);
        if (clean != null && !clean.equals(value)) {
            value = clean;
            listener.run();
        }
    }

    public void reset() {
        set(def);
    }

    void setListener(Runnable r) {
        listener = r;
    }

    protected T sanitize(T v) {
        return v;
    }

    public abstract JsonElement save();

    public abstract void load(JsonElement json);

    public abstract String display();

    public static final class Bool extends Setting<Boolean> {
        public Bool(String id, String label, boolean def) {
            super(id, label, def);
        }

        public boolean on() {
            return value;
        }

        public void toggle() {
            set(!value);
        }

        @Override
        public JsonElement save() {
            return new JsonPrimitive(value);
        }

        @Override
        public void load(JsonElement j) {
            if (j.isJsonPrimitive() && j.getAsJsonPrimitive().isBoolean()) set(j.getAsBoolean());
        }

        @Override
        public String display() {
            return value ? "On" : "Off";
        }
    }

    public static final class Num extends Setting<Double> {
        public final double min;
        public final double max;
        public final double step;

        public Num(String id, String label, double def, double min, double max, double step) {
            super(id, label, def);
            this.min = min;
            this.max = max;
            this.step = step;
        }

        @Override
        protected Double sanitize(Double v) {
            if (v == null || v.isNaN() || v.isInfinite()) return null;
            double snapped = min + Math.round((v - min) / step) * step;
            snapped = Math.round(snapped * 1000.0) / 1000.0;
            return Math.max(min, Math.min(max, snapped));
        }

        public double val() {
            return value;
        }

        public int asInt() {
            return (int) Math.round(value);
        }

        public double fraction() {
            return (value - min) / (max - min);
        }

        public void setFraction(double f) {
            set(min + Math.max(0, Math.min(1, f)) * (max - min));
        }

        @Override
        public JsonElement save() {
            return new JsonPrimitive(value);
        }

        @Override
        public void load(JsonElement j) {
            if (j.isJsonPrimitive() && j.getAsJsonPrimitive().isNumber()) set(j.getAsDouble());
        }

        @Override
        public String display() {
            return step >= 1 ? Integer.toString(asInt()) : String.format(Locale.ROOT, "%.2f", value);
        }
    }

    public static final class Mode extends Setting<String> {
        private final String[] options;

        public Mode(String id, String label, String... options) {
            super(id, label, options[0]);
            this.options = options;
        }

        @Override
        protected String sanitize(String v) {
            return Arrays.asList(options).contains(v) ? v : null;
        }

        public boolean is(String option) {
            return value.equals(option);
        }

        public void next() {
            set(options[(Arrays.asList(options).indexOf(value) + 1) % options.length]);
        }

        @Override
        public JsonElement save() {
            return new JsonPrimitive(value);
        }

        @Override
        public void load(JsonElement j) {
            if (j.isJsonPrimitive()) set(j.getAsString());
        }

        @Override
        public String display() {
            return value;
        }
    }

    /** ARGB colour. */
    public static final class Color extends Setting<Integer> {
        public Color(String id, String label, int argb) {
            super(id, label, argb);
        }

        public int argb() {
            return value;
        }

        /** channel: 0 = red, 1 = green, 2 = blue, 3 = alpha */
        public int channel(int c) {
            return (value >>> shift(c)) & 0xFF;
        }

        public void setChannel(int c, int v) {
            int s = shift(c);
            set((value & ~(0xFF << s)) | (Math.max(0, Math.min(255, v)) << s));
        }

        private static int shift(int c) {
            return c == 3 ? 24 : 16 - c * 8;
        }

        @Override
        public JsonElement save() {
            return new JsonPrimitive(display());
        }

        @Override
        public void load(JsonElement j) {
            if (!j.isJsonPrimitive()) return;
            String s = j.getAsString();
            if (!s.matches("#[0-9a-fA-F]{8}")) return;
            set((int) Long.parseLong(s.substring(1), 16));
        }

        @Override
        public String display() {
            return String.format(Locale.ROOT, "#%08X", value);
        }
    }
}

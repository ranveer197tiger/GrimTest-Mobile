package com.grimtest.mobile.core.testing;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.grimtest.mobile.core.ConfigManager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class TestHistory {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int LIMIT = 200;

    private final Path dir;
    private final List<TestRecord> records = new ArrayList<>();

    public TestHistory(Path dir) {
        this.dir = dir;
    }

    public List<TestRecord> records() {
        return Collections.unmodifiableList(records);
    }

    public void load() {
        records.clear();
        Path f = dir.resolve("history.json");
        if (!Files.exists(f)) return;
        try {
            TestRecord[] saved = GSON.fromJson(Files.readString(f), TestRecord[].class);
            if (saved != null) records.addAll(Arrays.asList(saved));
            records.removeIf(r -> r == null || r.scenario == null || r.verdict == null);
        } catch (IOException | RuntimeException e) {
            try {
                Files.move(f, f.resolveSibling("history.json.corrupt-" + System.currentTimeMillis()));
            } catch (IOException ignored) {
                records.clear();
            }
        }
    }

    public void add(TestRecord r) throws IOException {
        records.add(r);
        while (records.size() > LIMIT) records.remove(0);
        ConfigManager.writeAtomic(dir.resolve("history.json"), GSON.toJson(records));
    }

    /** Writes a JSON and a readable text report; returns the text report's path. */
    public Path export() throws IOException {
        String stamp = Instant.now().toString().replace(':', '-').replaceAll("\\..*", "");
        ConfigManager.writeAtomic(dir.resolve("reports").resolve("report-" + stamp + ".json"), GSON.toJson(records));
        Path text = dir.resolve("reports").resolve("report-" + stamp + ".txt");
        ConfigManager.writeAtomic(text, render());
        return text;
    }

    public String render() {
        StringBuilder b = new StringBuilder("GrimTest Mobile report\n======================\n");
        for (Verdict v : Verdict.values()) {
            b.append(v).append(": ").append(records.stream().filter(r -> r.verdict == v).count()).append('\n');
        }
        for (TestRecord r : records) {
            b.append('\n').append(Instant.ofEpochMilli(r.startedAt)).append("  ").append(r.scenario)
                    .append("\n  result: ").append(r.verdict).append(" - ").append(r.reason)
                    .append("\n  executed: ").append(r.executed)
                    .append(", server confirmed: ").append(r.serverConfirmed)
                    .append(", violation observed: ").append(r.violationObserved()).append('\n');
            r.violations.forEach(x -> b.append("  flag: ").append(x.check()).append(" vl=").append(x.level())
                    .append(' ').append(x.detail()).append('\n'));
            r.observations.forEach((k, val) -> b.append("  ").append(k).append(": ").append(val).append('\n'));
        }
        return b.toString();
    }
}

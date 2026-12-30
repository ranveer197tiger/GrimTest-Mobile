package com.grimtest.mobile.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Profiles are stored as profiles/NAME.json; active.txt remembers the current one. */
public final class ConfigManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final long DEBOUNCE_MS = 1500;

    private final Path dir;
    private final ModuleRegistry registry;
    private String profile = "default";
    private String warning = "";
    private boolean loading;
    private long dirtyAt;

    public ConfigManager(Path dir, ModuleRegistry registry) {
        this.dir = dir;
        this.registry = registry;
        registry.onChange(this::markDirty);
    }

    public String profile() {
        return profile;
    }

    public String warning() {
        return warning;
    }

    public static String cleanName(String raw) {
        String s = raw == null ? "" : raw.trim().replaceAll("[^A-Za-z0-9_-]", "");
        return s.length() > 24 ? s.substring(0, 24) : s;
    }

    private Path file(String name) {
        return dir.resolve("profiles").resolve(name + ".json");
    }

    public void markDirty() {
        if (!loading && dirtyAt == 0) dirtyAt = System.currentTimeMillis();
    }

    public void tick(long now) {
        if (dirtyAt != 0 && now - dirtyAt >= DEBOUNCE_MS) save();
    }

    public void load() {
        String active = "default";
        try {
            Path p = dir.resolve("active.txt");
            if (Files.exists(p)) active = cleanName(Files.readString(p));
        } catch (IOException e) {
            warning = "Could not read active profile: " + e.getMessage();
        }
        read(active.isEmpty() ? "default" : active);
    }

    /** Discards unsaved changes and reads the current profile again. */
    public void reload() {
        read(profile);
    }

    /** Saves the current profile, then loads another. */
    public boolean switchTo(String name) {
        String clean = cleanName(name);
        if (clean.isEmpty() || !Files.exists(file(clean))) return false;
        save();
        read(clean);
        return true;
    }

    /** Copies the current state into a new profile and makes it active. */
    public boolean create(String name) {
        String clean = cleanName(name);
        if (clean.isEmpty() || Files.exists(file(clean))) return false;
        save();
        profile = clean;
        save();
        return true;
    }

    public boolean delete(String name) {
        String clean = cleanName(name);
        if (clean.equals("default") || clean.isEmpty()) return false;
        try {
            if (!Files.deleteIfExists(file(clean))) return false;
        } catch (IOException e) {
            warning = "Delete failed: " + e.getMessage();
            return false;
        }
        if (clean.equals(profile)) read("default");
        return true;
    }

    public List<String> profiles() {
        List<String> out = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir.resolve("profiles"))) {
            files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".json"))
                    .map(n -> n.substring(0, n.length() - 5)).sorted().forEach(out::add);
        } catch (IOException e) {
            warning = "No profiles saved yet";
        }
        if (!out.contains(profile)) out.add(profile);
        return out;
    }

    private void read(String name) {
        loading = true;
        try {
            profile = name;
            for (Module m : registry.all()) {
                m.setEnabled(false);
                m.settings().forEach(Setting::reset);
                m.setEnabled(m.defaultEnabled());
            }
            Path f = file(name);
            if (Files.exists(f)) apply(JsonParser.parseString(Files.readString(f)).getAsJsonObject());
        } catch (IOException | RuntimeException e) {
            backupCorrupt(file(name));
            warning = "Profile '" + name + "' was unreadable; defaults loaded and the file was backed up";
        } finally {
            loading = false;
        }
        writeActive();
        dirtyAt = 0;
    }

    private void apply(JsonObject root) {
        JsonElement mods = root.get("modules");
        if (mods == null || !mods.isJsonObject()) return;
        for (Module m : registry.all()) {
            JsonElement e = mods.getAsJsonObject().get(m.id);
            if (e == null || !e.isJsonObject()) continue;
            JsonObject o = e.getAsJsonObject();
            JsonElement settings = o.get("settings");
            if (settings != null && settings.isJsonObject()) {
                for (Setting<?> s : m.settings()) {
                    JsonElement v = settings.getAsJsonObject().get(s.id);
                    if (v != null) tryLoad(s, v);
                }
            }
            JsonElement key = o.get("key");
            if (key != null && key.isJsonPrimitive() && key.getAsJsonPrimitive().isNumber()) m.setKey(key.getAsInt());
            JsonElement on = o.get("enabled");
            if (on != null && on.isJsonPrimitive()) m.setEnabled(on.getAsBoolean());
        }
    }

    private void tryLoad(Setting<?> s, JsonElement v) {
        try {
            s.load(v);
        } catch (RuntimeException e) {
            warning = "Ignored a bad value for " + s.id;
        }
    }

    public boolean save() {
        JsonObject mods = new JsonObject();
        for (Module m : registry.all()) {
            JsonObject o = new JsonObject();
            o.addProperty("enabled", m.isEnabled());
            o.addProperty("key", m.key());
            JsonObject settings = new JsonObject();
            for (Setting<?> s : m.settings()) settings.add(s.id, s.save());
            o.add("settings", settings);
            mods.add(m.id, o);
        }
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        root.add("modules", mods);
        dirtyAt = 0;
        try {
            writeAtomic(file(profile), GSON.toJson(root));
        } catch (IOException e) {
            warning = "Save failed: " + e.getMessage();
            return false;
        }
        writeActive();
        return true;
    }

    private void writeActive() {
        try {
            writeAtomic(dir.resolve("active.txt"), profile);
        } catch (IOException e) {
            warning = "Could not remember the active profile: " + e.getMessage();
        }
    }

    public static void writeAtomic(Path target, String content) throws IOException {
        Files.createDirectories(target.getParent());
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.writeString(tmp, content, StandardCharsets.UTF_8);
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private void backupCorrupt(Path f) {
        try {
            if (Files.exists(f)) {
                Files.move(f, f.resolveSibling(f.getFileName() + ".corrupt-" + System.currentTimeMillis()));
            }
        } catch (IOException e) {
            warning = "Could not back up corrupted file: " + e.getMessage();
        }
    }
}

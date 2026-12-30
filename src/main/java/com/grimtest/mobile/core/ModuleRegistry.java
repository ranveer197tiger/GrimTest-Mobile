package com.grimtest.mobile.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

public final class ModuleRegistry {
    private final List<Module> modules = new ArrayList<>();
    private final Set<String> ids = new HashSet<>();
    private final Set<String> names = new HashSet<>();
    private final BooleanSupplier authorized;
    private Runnable listener = () -> { };
    private BiConsumer<Module, Throwable> errorLog = (m, t) -> { };

    public ModuleRegistry(BooleanSupplier authorized) {
        this.authorized = authorized;
    }

    public <M extends Module> M register(M module) {
        if (!ids.add(module.id) || !names.add(module.name.toLowerCase(Locale.ROOT))) {
            throw new IllegalStateException("Duplicate module: " + module.name);
        }
        module.setListener(() -> listener.run());
        modules.add(module);
        return module;
    }

    public void onChange(Runnable r) {
        listener = r;
    }

    public void onError(BiConsumer<Module, Throwable> log) {
        errorLog = log;
    }

    public List<Module> all() {
        return Collections.unmodifiableList(modules);
    }

    public Module get(String id) {
        for (Module m : modules) {
            if (m.id.equals(id)) return m;
        }
        return null;
    }

    /** With a query, searches every category; otherwise lists one category. */
    public List<Module> view(Category category, String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<Module> out = new ArrayList<>();
        for (Module m : modules) {
            if (q.isEmpty() ? m.category == category : m.name.toLowerCase(Locale.ROOT).contains(q)) out.add(m);
        }
        return out;
    }

    /** True when the module is enabled and allowed to act right now. */
    public boolean active(Module m) {
        return m.isEnabled() && (!m.requiresTestEnvironment() || authorized.getAsBoolean());
    }

    public <T> void dispatch(Class<T> type, Consumer<T> action) {
        for (int i = 0; i < modules.size(); i++) {
            Module m = modules.get(i);
            if (type.isInstance(m) && active(m)) run(m, () -> action.accept(type.cast(m)));
        }
    }

    public void tick() {
        for (int i = 0; i < modules.size(); i++) {
            Module m = modules.get(i);
            if (active(m)) run(m, m::onTick);
        }
    }

    /** Runs module code so that one broken module can never crash the client. */
    public void run(Module m, Runnable code) {
        try {
            code.run();
        } catch (RuntimeException | LinkageError e) {
            errorLog.accept(m, e);
            m.recordError(e);
        }
    }
}

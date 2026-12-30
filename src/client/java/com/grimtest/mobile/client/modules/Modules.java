package com.grimtest.mobile.client.modules;

import com.grimtest.mobile.core.ModuleRegistry;

public final class Modules {
    private Modules() {
    }

    public static void registerAll(ModuleRegistry r) {
        Crystal.register(r);
        Combat.register(r);
        Mace.register(r);
        Cart.register(r);
        Uhc.register(r);
        Visuals.register(r);
        Diagnostics.register(r);
    }
}

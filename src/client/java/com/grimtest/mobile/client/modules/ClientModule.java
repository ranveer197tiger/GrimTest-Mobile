package com.grimtest.mobile.client.modules;

import com.grimtest.mobile.client.GrimTestClient;
import com.grimtest.mobile.client.util.Macro;
import com.grimtest.mobile.core.Category;
import com.grimtest.mobile.core.Module;
import com.grimtest.mobile.core.Setting;
import net.minecraft.client.Minecraft;

public abstract class ClientModule extends Module {
    protected static final Minecraft mc = Minecraft.getInstance();

    protected ClientModule(String id, String name, Category category, String description) {
        super(id, name, category, description);
    }

    protected final Setting.Num num(String key, String label, double def, double min, double max, double step) {
        return add(new Setting.Num(key, label, def, min, max, step));
    }

    protected final Setting.Bool bool(String key, String label, boolean def) {
        return add(new Setting.Bool(key, label, def));
    }

    protected final Setting.Color color(String key, String label, int argb) {
        return add(new Setting.Color(key, label, argb));
    }

    protected final boolean busy() {
        return GrimTestClient.macros().busy();
    }

    protected final boolean start(Macro macro) {
        return GrimTestClient.macros().start(this, macro);
    }

    /** Most modules pause while any screen is open. */
    protected boolean ticksWithScreen() {
        return false;
    }

    @Override
    public final void onTick() {
        if (mc.screen == null || ticksWithScreen()) tick();
    }

    protected void tick() {
    }

    @Override
    public void onDisable() {
        GrimTestClient.macros().abortOwnedBy(this);
    }
}

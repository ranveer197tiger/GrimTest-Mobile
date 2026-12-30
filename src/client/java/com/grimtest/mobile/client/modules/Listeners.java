package com.grimtest.mobile.client.modules;

import net.minecraft.world.entity.Entity;

/** Optional events a module can subscribe to by implementing the interface. */
public final class Listeners {
    private Listeners() {
    }

    /** Fires before an attack packet is sent, whether the player or a module attacks. */
    public interface Attack {
        void onAttack(Entity target);
    }

    /** Fires once per rendered frame inside a gizmo collection. */
    public interface Render {
        void onRender(float partialTick);
    }

    /** A short status line for the HUD, or null. */
    public interface Hud {
        String hudLine();
    }

    /** The server changed the local player's velocity. */
    public interface Velocity {
        void onVelocity();
    }

    /** The server corrected the local player's position. */
    public interface Correction {
        void onCorrection();
    }

    public interface InventoryClick {
        void onInventoryClick(int slot, String type);
    }
}

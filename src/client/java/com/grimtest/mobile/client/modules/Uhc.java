package com.grimtest.mobile.client.modules;

import com.grimtest.mobile.client.mixin.MinecraftAccessor;
import com.grimtest.mobile.client.util.Game;
import com.grimtest.mobile.client.util.Items2;
import com.grimtest.mobile.client.util.Macro;
import com.grimtest.mobile.core.Category;
import com.grimtest.mobile.core.ModuleRegistry;
import com.grimtest.mobile.core.Setting;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Locale;
import java.util.function.Predicate;

/** UHC and pot PvP modules. */
final class Uhc {
    private Uhc() {
    }

    static void register(ModuleRegistry r) {
        r.register(new AutoPot());
        r.register(new PotMacro());
        r.register(new PotionRefill());
        r.register(new ShieldBreak());
        r.register(new PearlMacro());
        r.register(new JumpReset());
        r.register(new FakeLag());
        r.register(new FastXp());
        r.register(new Velocity());
    }

    abstract static class Base extends ClientModule {
        Base(String id, String name, String description) {
            this(id, name, Category.PLAYER, description);
        }

        Base(String id, String name, Category category, String description) {
            super(id, name, category, description);
            testEnvironmentOnly();
        }

        /** Looks at the ground, throws the matching item, restores the view and slot. */
        protected boolean throwDown(Predicate<ItemStack> match) {
            if (busy() || Game.hotbar(match) < 0) return false;
            float yaw = mc.player.getYRot();
            float pitch = mc.player.getXRot();
            return start(new Macro()
                    .now(() -> {
                        if (!Game.select(match)) return false;
                        Game.rotate(yaw, 90);
                        return Game.use();
                    })
                    .then(2, () -> true)
                    .cleanup(() -> {
                        if (Game.ready()) Game.rotate(yaw, pitch);
                    }));
        }
    }

    static final class AutoPot extends Base {
        private final Setting.Num health = num("health", "Below health", 12, 1, 19, 1);
        private final Setting.Num cooldown = num("cooldown", "Cooldown (ticks)", 20, 5, 100, 1);
        private int waiting;

        AutoPot() {
            super("auto_pot", "Auto Pot", "Throws a healing splash when health is low");
        }

        @Override
        protected void tick() {
            if (waiting-- > 0 || mc.player.getHealth() > health.val()) return;
            if (throwDown(s -> Items2.splash(s, "minecraft:instant_health"))) waiting = cooldown.asInt();
        }
    }

    static final class PotMacro extends Base {
        private final Setting.Mode effect = add(new Setting.Mode("effect", "Effect",
                "any", "instant_health", "speed", "strength", "fire_resistance", "regeneration"));

        PotMacro() {
            super("pot_macro", "Pot Macro", "Throws a chosen splash potion at your feet");
            macro(NO_KEY);
        }

        @Override
        public void onTrigger() {
            String id = effect.is("any") ? "" : "minecraft:" + effect.get();
            if (!throwDown(s -> Items2.splash(s, id))) Game.message("No matching splash potion in the hotbar");
        }
    }

    static final class PotionRefill extends Base {
        private final Setting.Num delay = num("delay", "Delay (ticks)", 3, 1, 20, 1);
        private int waiting;

        PotionRefill() {
            super("potion_refill", "Potion Refill", Category.UTILITY, "Fills empty hotbar slots with healing splashes");
        }

        @Override
        protected void tick() {
            if (busy() || waiting-- > 0) return;
            int from = Game.backpack(s -> Items2.splash(s, "minecraft:instant_health"));
            if (from < 0) return;
            for (int i = 0; i < 9; i++) {
                if (Game.stack(i).isEmpty()) {
                    Game.swap(from, i);
                    waiting = delay.asInt();
                    return;
                }
            }
        }
    }

    static final class ShieldBreak extends Base implements Listeners.Attack {
        private int back = -1;
        private int wait;

        ShieldBreak() {
            super("auto_shield_break", "Auto Shield Break", "Uses an axe on a blocking target");
        }

        @Override
        public void onAttack(Entity target) {
            if (back >= 0 || busy() || !(target instanceof LivingEntity t) || !t.isBlocking()
                    || Items2.axe(mc.player.getMainHandItem())) return;
            int axe = Game.hotbar(Items2::axe);
            if (axe < 0) return;
            back = Game.slot();
            wait = 2;
            Game.slot(axe);
        }

        @Override
        protected void tick() {
            if (back >= 0 && wait-- <= 0) {
                Game.slot(back);
                back = -1;
            }
        }

        @Override
        public void onDisable() {
            if (back >= 0 && Game.ready()) Game.slot(back);
            back = -1;
            super.onDisable();
        }
    }

    static final class PearlMacro extends Base {
        PearlMacro() {
            super("pearl_macro", "Pearl Macro", "Throws a pearl and returns to your item");
            macro(NO_KEY);
        }

        @Override
        public void onTrigger() {
            if (busy()) return;
            if (Game.hotbar(Items2.of(Items.ENDER_PEARL)) < 0) {
                Game.message("No ender pearl in the hotbar");
                return;
            }
            start(new Macro().now(() -> Game.select(Items2.of(Items.ENDER_PEARL)) && Game.use()).then(2, () -> true));
        }
    }

    static final class JumpReset extends Base implements Listeners.Velocity {
        JumpReset() {
            super("auto_jump_reset", "Auto Jump Reset", "Jumps as knockback arrives");
        }

        @Override
        public void onVelocity() {
            Vec3 v = mc.player.getDeltaMovement();
            if (mc.screen == null && mc.player.onGround() && v.horizontalDistance() > 0.1) mc.player.jumpFromGround();
        }
    }

    /** Draws where you were a moment ago, which is what a lagging observer would see. */
    static final class FakeLag extends Base implements Listeners.Render, Listeners.Hud {
        private final Setting.Num delay = num("delay_ms", "Simulated delay (ms)", 200, 50, 1000, 50);
        private final Setting.Color color = color("color", "Ghost colour", 0xFFAA55FF);
        private final ArrayDeque<Vec3> trail = new ArrayDeque<>();

        FakeLag() {
            super("fake_lag", "Fake Lag", "Local lag ghost; no packets are delayed");
            status(Status.SIMULATION);
        }

        @Override
        protected void tick() {
            trail.addLast(mc.player.position());
            while (trail.size() > delay.asInt() / 50 + 1) trail.removeFirst();
        }

        @Override
        public void onRender(float partial) {
            Vec3 ghost = trail.peekFirst();
            if (ghost == null) return;
            Gizmos.cuboid(mc.player.getDimensions(mc.player.getPose()).makeBoundingBox(ghost),
                    GizmoStyle.stroke(color.argb(), 2));
        }

        @Override
        public String hudLine() {
            Vec3 ghost = trail.peekFirst();
            return ghost == null ? null
                    : String.format(Locale.ROOT, "server view %.2f blocks behind", ghost.distanceTo(mc.player.position()));
        }

        @Override
        public void onDisable() {
            trail.clear();
            super.onDisable();
        }
    }

    static final class FastXp extends Base {
        private final Setting.Num delay = num("delay", "Delay (ticks)", 1, 0, 4, 1);

        FastXp() {
            super("fast_xp", "Fast XP", Category.UTILITY, "Throws held XP bottles faster");
        }

        @Override
        protected void tick() {
            if (mc.options.keyUse.isDown() && mc.player.getMainHandItem().is(Items.EXPERIENCE_BOTTLE)) {
                ((MinecraftAccessor) mc).grimtest$setRightClickDelay(delay.asInt());
            }
        }
    }

    /** Measures the knockback you received and how far it moved you. Changes nothing. */
    static final class Velocity extends Base implements Listeners.Velocity, Listeners.Hud {
        private Vec3 origin;
        private double received;
        private int ticks;
        private String last = "waiting for knockback";

        Velocity() {
            super("velocity", "Velocity", "Knockback diagnostic; velocity is never altered");
            status(Status.DIAGNOSTIC);
        }

        @Override
        public void onVelocity() {
            origin = mc.player.position();
            received = mc.player.getDeltaMovement().horizontalDistance();
            ticks = 0;
        }

        @Override
        protected void tick() {
            if (origin != null && ++ticks >= 10) {
                double moved = mc.player.position().subtract(origin).horizontalDistance();
                last = String.format(Locale.ROOT, "received %.2f b/t, moved %.2f blocks in 10 ticks", received, moved);
                origin = null;
            }
        }

        @Override
        public String hudLine() {
            return last;
        }
    }
}

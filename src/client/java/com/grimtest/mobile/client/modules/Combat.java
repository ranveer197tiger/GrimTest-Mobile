package com.grimtest.mobile.client.modules;

import com.grimtest.mobile.client.GrimTestClient;
import com.grimtest.mobile.client.util.Game;
import com.grimtest.mobile.client.util.Items2;
import com.grimtest.mobile.core.Category;
import com.grimtest.mobile.core.ModuleRegistry;
import com.grimtest.mobile.core.Setting;
import com.grimtest.mobile.core.math.CombatMath;
import net.minecraft.client.KeyMapping;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/** Sword combat modules. */
final class Combat {
    private Combat() {
    }

    static void register(ModuleRegistry r) {
        r.register(new Triggerbot());
        r.register(new AimAssist());
        r.register(new SilentAim());
        r.register(new KillAura());
        r.register(new WTap());
        r.register(new BreachSwap());
    }

    abstract static class Targeted extends ClientModule {
        protected final Setting.Bool players = bool("players", "Target players", true);
        protected final Setting.Bool mobs = bool("mobs", "Target mobs", true);
        protected final Setting.Bool weaponOnly = bool("weapon_only", "Only with a weapon", true);

        Targeted(String id, String name, String description) {
            super(id, name, Category.COMBAT, description);
            testEnvironmentOnly();
        }

        protected boolean armed() {
            return !weaponOnly.on() || Items2.weapon(mc.player.getMainHandItem());
        }
    }

    static final class Triggerbot extends Targeted {
        private final Setting.Num charge = num("charge", "Attack charge", 0.95, 0.5, 1, 0.05);
        private final Setting.Num reaction = num("reaction", "Reaction (ticks)", 1, 0, 10, 1);
        private int seen;

        Triggerbot() {
            super("triggerbot", "Triggerbot", "Attacks what is under the crosshair");
        }

        @Override
        protected void tick() {
            if (busy() || mc.player.isUsingItem() || !armed()
                    || !(mc.hitResult instanceof EntityHitResult hit)
                    || !Game.isTarget(hit.getEntity(), players.on(), mobs.on())) {
                seen = 0;
                return;
            }
            if (seen++ >= reaction.asInt() && Game.charge() >= charge.val()) {
                Game.attack(hit.getEntity());
                seen = 0;
            }
        }
    }

    /** Visibly turns the camera toward the nearest target. */
    static final class AimAssist extends Targeted {
        private final Setting.Num range = num("range", "Range", 4.5, 2, 8, 0.5);
        private final Setting.Num fov = num("fov", "Field of view", 70, 10, 180, 5);
        private final Setting.Num speed = num("speed", "Degrees per tick", 5, 1, 30, 1);

        AimAssist() {
            super("aim_assist", "Aim Assist", "Moves your camera toward a target");
        }

        @Override
        protected void tick() {
            if (!armed()) return;
            LivingEntity t = Game.nearest(range.val(), players.on(), mobs.on(), fov.val());
            if (t == null || !mc.player.hasLineOfSight(t)) return;
            Vec3 d = t.getBoundingBox().getCenter().subtract(mc.player.getEyePosition());
            Game.rotate(CombatMath.approach(mc.player.getYRot(), CombatMath.yawTo(d.x, d.z), (float) speed.val()),
                    CombatMath.approach(mc.player.getXRot(), CombatMath.pitchTo(d.x, d.y, d.z), (float) speed.val() / 2));
        }
    }

    /** Preview only: shows the rotation a silent aim would use. Sends nothing. */
    static final class SilentAim extends Targeted implements Listeners.Render, Listeners.Hud {
        private final Setting.Num range = num("range", "Range", 4.5, 2, 8, 0.5);
        private final Setting.Color color = color("color", "Marker colour", 0xFFFF55FF);
        private LivingEntity target;

        SilentAim() {
            super("silent_aim", "Silent Aim", "Preview of hidden-aim rotation; never sends it");
            status(Status.SIMULATION);
        }

        @Override
        protected void tick() {
            target = armed() ? Game.nearest(range.val(), players.on(), mobs.on(), 120) : null;
        }

        @Override
        public void onRender(float partial) {
            if (target == null || !target.isAlive()) return;
            Vec3 eye = mc.player.getEyePosition(partial);
            Vec3 aim = target.getBoundingBox().getCenter();
            Gizmos.line(eye.add(mc.player.getViewVector(partial)), aim, color.argb(), 2).setAlwaysOnTop();
            Gizmos.cuboid(target.getBoundingBox(), GizmoStyle.stroke(color.argb(), 2)).setAlwaysOnTop();
        }

        @Override
        public String hudLine() {
            return target == null ? "no target"
                    : String.format(Locale.ROOT, "would differ %.1f deg", Game.angleTo(target));
        }
    }

    static final class KillAura extends Targeted {
        private final Setting.Num range = num("range", "Range", 3, 2, 6, 0.1);
        private final Setting.Num fov = num("fov", "Field of view", 360, 30, 360, 10);
        private final Setting.Num turn = num("turn", "Degrees per tick", 180, 5, 180, 5);
        private final Setting.Num charge = num("charge", "Attack charge", 0.95, 0.5, 1, 0.05);

        KillAura() {
            super("kill_aura", "Kill Aura", "Turns to nearby targets and attacks them");
        }

        @Override
        protected void tick() {
            if (busy() || mc.player.isUsingItem() || !armed()) return;
            LivingEntity t = Game.nearest(range.val() + 1, players.on(), mobs.on(), fov.val());
            if (t == null || Game.reachTo(t) > range.val() || !mc.player.hasLineOfSight(t)) return;
            Vec3 d = t.getBoundingBox().getCenter().subtract(mc.player.getEyePosition());
            Game.rotate(CombatMath.approach(mc.player.getYRot(), CombatMath.yawTo(d.x, d.z), (float) turn.val()),
                    CombatMath.approach(mc.player.getXRot(), CombatMath.pitchTo(d.x, d.y, d.z), (float) turn.val()));
            if (Game.angleTo(t) < 12 && Game.charge() >= charge.val()) Game.attack(t);
        }
    }

    static final class WTap extends ClientModule implements Listeners.Attack {
        private final Setting.Num ticks = num("ticks", "Release (ticks)", 1, 1, 5, 1);
        private int releasing;

        WTap() {
            super("w_tap", "W-Tap", Category.COMBAT, "Resets sprint after each hit");
            testEnvironmentOnly();
        }

        @Override
        public void onAttack(Entity target) {
            if (target instanceof LivingEntity && mc.player.isSprinting() && mc.options.keyUp.isDown()) {
                releasing = ticks.asInt() + 1;
            }
        }

        @Override
        protected void tick() {
            if (releasing == 0) return;
            if (--releasing > 0) {
                mc.options.keyUp.setDown(false);
                mc.player.setSprinting(false);
            } else {
                KeyMapping.setAll();
            }
        }

        @Override
        public void onDisable() {
            releasing = 0;
            KeyMapping.setAll();
            super.onDisable();
        }
    }

    static final class BreachSwap extends ClientModule implements Listeners.Attack {
        private final Setting.Bool armored = bool("armored_only", "Only armoured or blocking", true);
        private int back = -1;
        private int wait;

        BreachSwap() {
            super("breach_swap", "Breach Swap", Category.COMBAT, "Hits with a Breach mace, then swaps back");
            testEnvironmentOnly();
        }

        @Override
        public void onAttack(Entity target) {
            if (back >= 0 || GrimTestClient.macros().busy() || !(target instanceof LivingEntity living)) return;
            if (armored.on() && living.getArmorValue() == 0 && !living.isBlocking()) return;
            int mace = Game.hotbar(s -> Items2.enchanted(s, "minecraft:breach"));
            if (mace < 0 || mace == Game.slot()) return;
            back = Game.slot();
            wait = 1;
            Game.slot(mace);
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
}

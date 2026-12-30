package com.grimtest.mobile.client.modules;

import com.grimtest.mobile.client.GrimTestClient;
import com.grimtest.mobile.client.mixin.MinecraftAccessor;
import com.grimtest.mobile.client.util.Game;
import com.grimtest.mobile.client.util.Items2;
import com.grimtest.mobile.client.util.Macro;
import com.grimtest.mobile.core.Category;
import com.grimtest.mobile.core.ModuleRegistry;
import com.grimtest.mobile.core.Setting;
import com.grimtest.mobile.core.math.CombatMath;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;

/** Mace, spear lunge, pearl, wind charge and elytra modules. */
final class Mace {
    private Mace() {
    }

    static void register(ModuleRegistry r) {
        r.register(new AutoLunge());
        r.register(new AutoMace());
        r.register(new MaceSwap());
        r.register(new PearlCatch());
        r.register(new Ebounce());
        r.register(new WindMacro("elytra_wind_charge", "Elytra Wind Charge", "Wind charge boost while gliding", true, false));
        r.register(new WindMacro("wind_charge_macro", "Wind Charge Macro", "Jump and throw a wind charge below you", false, true));
        r.register(new WindMacro("short_wind_charge", "Short Wind Charge", "Small hop: wind charge without jumping", false, false));
    }

    abstract static class MaceBase extends ClientModule {
        MaceBase(String id, String name, String description) {
            super(id, name, Category.MOVEMENT, description);
            testEnvironmentOnly();
        }
    }

    static final class AutoLunge extends MaceBase {
        private final Setting.Bool autoSelect = bool("auto_select", "Find a lunge spear", true);
        private final Setting.Num cooldown = num("cooldown", "Cooldown (ticks)", 20, 5, 60, 1);
        private int waiting;

        AutoLunge() {
            super("auto_lunge", "Auto Lunge", "Jabs with a Lunge spear on a key press");
            macro(GLFW.GLFW_KEY_N);
        }

        @Override
        protected void tick() {
            if (waiting > 0) waiting--;
        }

        @Override
        public void onTrigger() {
            if (busy() || waiting > 0) return;
            boolean held = lunge(mc.player.getMainHandItem());
            int slot = held ? Game.slot() : autoSelect.on() ? Game.hotbar(AutoLunge::lunge) : -1;
            if (slot < 0) {
                Game.message("No spear with Lunge " + (autoSelect.on() ? "in the hotbar" : "in hand"));
                return;
            }
            waiting = cooldown.asInt();
            start(new Macro()
                    .now(() -> {
                        Game.slot(slot);
                        return true;
                    })
                    .when(() -> Game.charge() >= 0.95f, 40, () -> {
                        if (!lunge(mc.player.getMainHandItem())) return false;
                        ((MinecraftAccessor) mc).grimtest$startAttack();
                        return true;
                    })
                    .then(3, () -> true));
        }

        private static boolean lunge(net.minecraft.world.item.ItemStack s) {
            return Items2.spear(s) && Items2.enchanted(s, "minecraft:lunge");
        }
    }

    /** Attacks at the moment a smash is possible and records expected against observed damage. */
    static final class AutoMace extends MaceBase implements Listeners.Hud {
        private final Setting.Num minFall = num("min_fall", "Minimum fall", 2, 1.6, 20, 0.1);
        private final Setting.Bool players = bool("players", "Target players", true);
        private final Setting.Bool mobs = bool("mobs", "Target mobs", true);
        private LivingEntity pending;
        private float healthBefore;
        private double expected;
        private int airTicks;
        private int check;
        private String last = "waiting for a smash";

        AutoMace() {
            super("auto_mace", "Auto Mace", "Times a mace smash and records the result");
        }

        @Override
        protected void tick() {
            airTicks = mc.player.onGround() ? 0 : airTicks + 1;
            if (pending != null) {
                if (--check > 0) return;
                last = String.format(Locale.ROOT, "expected +%.1f, health change %.1f (%s)",
                        expected, healthBefore - pending.getHealth(), pending.getName().getString());
                GrimTestClient.LOG.info("Auto Mace: {}", last);
                pending = null;
                return;
            }
            if (busy() || mc.player.fallDistance < minFall.val() || mc.player.getDeltaMovement().y >= 0
                    || !mc.player.getMainHandItem().is(Items.MACE) || Game.charge() < 0.9f) return;
            LivingEntity t = Game.nearest(5, players.on(), mobs.on(), 360);
            if (t == null || !Game.inEntityReach(t)) return;
            expected = CombatMath.smashBonus(mc.player.fallDistance);
            healthBefore = t.getHealth();
            last = "hit after " + airTicks + " ticks airborne";
            Game.look(t.getBoundingBox().getCenter());
            Game.attack(t);
            pending = t;
            check = 8;
        }

        @Override
        public String hudLine() {
            return last;
        }
    }

    static final class MaceSwap extends MaceBase implements Listeners.Attack, Listeners.Hud {
        private final Setting.Num hold = num("restore_delay", "Restore after (ticks)", 1, 1, 10, 1);
        private int back = -1;
        private int wait;
        private int swaps;
        private int restored;

        MaceSwap() {
            super("mace_swap", "Mace Swap", "Swaps to a mace for falling hits, then restores");
        }

        @Override
        public void onAttack(Entity target) {
            if (back >= 0 || busy() || !(target instanceof LivingEntity) || mc.player.fallDistance <= 1.5
                    || mc.player.getMainHandItem().is(Items.MACE)) return;
            int mace = Game.hotbar(Items2.of(Items.MACE));
            if (mace < 0) return;
            back = Game.slot();
            wait = hold.asInt();
            swaps++;
            Game.slot(mace);
        }

        @Override
        protected void tick() {
            if (back >= 0 && wait-- <= 0) restore();
        }

        private void restore() {
            Game.slot(back);
            if (Game.slot() == back) restored++;
            back = -1;
        }

        @Override
        public void onDisable() {
            if (back >= 0 && Game.ready()) restore();
            super.onDisable();
        }

        @Override
        public String hudLine() {
            return restored + "/" + swaps + " swaps restored";
        }
    }

    static final class PearlCatch extends MaceBase {
        private final Setting.Num delay = num("delay", "Charge delay (ticks)", 2, 1, 20, 1);

        PearlCatch() {
            super("auto_pearl_catch", "Auto Pearl Catch", "Pearl, then a wind charge to push it");
            macro(NO_KEY);
        }

        @Override
        public void onTrigger() {
            if (Game.hotbar(Items2.of(Items.ENDER_PEARL)) < 0 || Game.hotbar(Items2.of(Items.WIND_CHARGE)) < 0) {
                Game.message("Needs ender pearl and wind charge in the hotbar");
                return;
            }
            start(new Macro()
                    .now(() -> Game.select(Items2.of(Items.ENDER_PEARL)) && Game.use())
                    .then(delay.asInt(), () -> Game.select(Items2.of(Items.WIND_CHARGE)) && Game.use())
                    .then(1, () -> true));
        }
    }

    static final class Ebounce extends MaceBase {
        private final Setting.Bool lockPitch = bool("lock_pitch", "Lock pitch", false);
        private final Setting.Num pitch = num("pitch", "Pitch", 75, -90, 90, 1);

        Ebounce() {
            super("ebounce", "Ebounce", "Keeps jumping and re-opening the elytra");
        }

        @Override
        protected void tick() {
            if (!mc.player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) return;
            mc.options.keyJump.setDown(true);
            if (lockPitch.on()) mc.player.setXRot((float) pitch.val());
            if (!mc.player.onGround() && !mc.player.isFallFlying() && mc.player.tryToStartFallFlying()) {
                mc.player.connection.send(new ServerboundPlayerCommandPacket(mc.player,
                        ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
            }
        }

        @Override
        public void onDisable() {
            KeyMapping.setAll();
            super.onDisable();
        }
    }

    /** The three wind charge macros differ only in their preconditions and whether they jump. */
    static final class WindMacro extends MaceBase {
        private final Setting.Num pitch;
        private final boolean glide;
        private final boolean jump;

        WindMacro(String id, String name, String description, boolean glide, boolean jump) {
            super(id, name, description);
            this.glide = glide;
            this.jump = jump;
            pitch = num("pitch", "Throw pitch", glide ? 45 : 90, -90, 90, 1);
            macro(NO_KEY);
        }

        @Override
        public void onTrigger() {
            if (busy()) return;
            if (Game.hotbar(Items2.of(Items.WIND_CHARGE)) < 0) {
                Game.message("No wind charge in the hotbar");
                return;
            }
            if (glide && !mc.player.isFallFlying()) {
                Game.message("Only works while gliding");
                return;
            }
            if (!glide && !mc.player.onGround()) return;
            float yaw = mc.player.getYRot();
            float oldPitch = mc.player.getXRot();
            start(new Macro()
                    .now(() -> {
                        if (!Game.select(Items2.of(Items.WIND_CHARGE))) return false;
                        if (jump) mc.player.jumpFromGround();
                        // While gliding, throw backwards so the burst pushes forwards.
                        Game.rotate(glide ? yaw + 180 : yaw, (float) pitch.val());
                        return Game.use();
                    })
                    .then(1, () -> true)
                    .cleanup(() -> {
                        if (Game.ready()) Game.rotate(yaw, oldPitch);
                    }));
        }
    }
}

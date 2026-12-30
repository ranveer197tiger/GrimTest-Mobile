package com.grimtest.mobile.client.modules;

import com.grimtest.mobile.client.GrimTestClient;
import com.grimtest.mobile.client.util.Game;
import com.grimtest.mobile.core.Category;
import com.grimtest.mobile.core.ModuleRegistry;
import com.grimtest.mobile.core.math.PacketStats;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.Entity;

import java.util.Locale;

/** Passive observation only: these read game state and change nothing, so they run anywhere. */
final class Diagnostics {
    private Diagnostics() {
    }

    static void register(ModuleRegistry r) {
        r.register(new Movement());
        r.register(new GroundState());
        r.register(new CombatTiming());
        r.register(new InventoryDiag());
        r.register(new PacketStability());
        r.register(new ViolationAlerts());
    }

    abstract static class Diag extends ClientModule implements Listeners.Hud {
        protected String line = "collecting";

        Diag(String id, String name, String description) {
            super(id, name, Category.GRIMTEST, description);
            status(Status.DIAGNOSTIC);
        }

        @Override
        protected boolean ticksWithScreen() {
            return true;
        }

        @Override
        public String hudLine() {
            return line;
        }
    }

    static final class Movement extends Diag implements Listeners.Correction {
        private int corrections;
        private double peak;

        Movement() {
            super("movement_diagnostics", "Movement Diagnostics", "Speed and server position corrections");
        }

        @Override
        protected void tick() {
            double dx = mc.player.getX() - mc.player.xo;
            double dz = mc.player.getZ() - mc.player.zo;
            double speed = Math.hypot(dx, dz) * 20;
            if (speed < 100) peak = Math.max(peak, speed);
            line = String.format(Locale.ROOT, "%.1f b/s (peak %.1f), corrections %d", speed, peak, corrections);
        }

        @Override
        public void onCorrection() {
            corrections++;
            GrimTestClient.LOG.info("Server corrected position (#{}) at {}", corrections, mc.player == null ? null : mc.player.position());
        }

        @Override
        public void onDisable() {
            corrections = 0;
            peak = 0;
            super.onDisable();
        }
    }

    static final class GroundState extends Diag {
        private int checked;
        private int mismatched;

        GroundState() {
            super("ground_state", "Ground State Check", "Compares the onGround flag with block collision");
        }

        @Override
        protected void tick() {
            if (mc.player.isPassenger() || mc.player.getAbilities().flying || mc.player.isInWater() || mc.player.onClimbable()) return;
            boolean support = !mc.level.noCollision(mc.player, mc.player.getBoundingBox().move(0, -0.05, 0));
            checked++;
            if (support != mc.player.onGround()) mismatched++;
            line = (mc.player.onGround() ? "ground" : "air") + ", mismatches " + mismatched + "/" + checked;
        }

        @Override
        public void onDisable() {
            checked = mismatched = 0;
            super.onDisable();
        }
    }

    static final class CombatTiming extends Diag implements Listeners.Attack {
        private long lastAttack;

        CombatTiming() {
            super("combat_timing", "Combat Timing", "Attack interval, charge and reach");
            line = "attack something";
        }

        @Override
        public void onAttack(Entity target) {
            long now = System.currentTimeMillis();
            double reach = Game.reachTo(target);
            line = String.format(Locale.ROOT, "%s ms, charge %.0f%%, reach %.2f%s",
                    lastAttack == 0 ? "-" : Long.toString(now - lastAttack), Game.charge() * 100, reach,
                    reach > mc.player.entityInteractionRange() ? " (OVER)" : "");
            lastAttack = now;
        }
    }

    static final class InventoryDiag extends Diag implements Listeners.InventoryClick {
        private int clicks;
        private int moving;
        private long last;
        private long fastest = Long.MAX_VALUE;

        InventoryDiag() {
            super("inventory_diagnostics", "Inventory Diagnostics", "Click speed and clicks while moving");
            line = "no clicks yet";
        }

        @Override
        public void onInventoryClick(int slot, String type) {
            long now = System.currentTimeMillis();
            if (last != 0) fastest = Math.min(fastest, now - last);
            last = now;
            clicks++;
            if (mc.player.input.getMoveVector().lengthSquared() > 0) moving++;
            line = clicks + " clicks, fastest " + (fastest == Long.MAX_VALUE ? "-" : fastest + " ms")
                    + ", while moving " + moving + " (last " + type + " slot " + slot + ")";
        }
    }

    static final class PacketStability extends Diag {
        private int ticks;

        PacketStability() {
            super("packet_stability", "Packet Stability", "Packet rate, stalls and ping");
        }

        @Override
        protected void tick() {
            if (++ticks < 20) return;
            ticks = 0;
            PacketStats.Snapshot s = GrimTestClient.packets().drain();
            PlayerInfo info = mc.player.connection.getPlayerInfo(mc.player.getUUID());
            line = "in " + s.inbound() + "/s, out " + s.outbound() + "/s, worst gap " + s.maxGapMs()
                    + " ms, stalls " + s.stalls() + ", ping " + (info == null ? "?" : info.getLatency() + " ms");
        }
    }

    /** Switches the on-screen GrimAC violation notice on or off. */
    static final class ViolationAlerts extends Diag {
        ViolationAlerts() {
            super("violation_alerts", "Violation Alerts", "Shows GrimAC flags reported by the server plugin");
            enabledByDefault();
        }

        @Override
        protected void tick() {
            String flag = GrimTestClient.testing().recentViolation();
            line = flag != null ? flag : GrimTestClient.session().bridge() ? "server plugin connected" : "no server plugin";
        }
    }
}

package com.grimtest.mobile.client.modules;

import com.grimtest.mobile.client.util.Game;
import com.grimtest.mobile.client.util.Items2;
import com.grimtest.mobile.client.util.Macro;
import com.grimtest.mobile.core.Category;
import com.grimtest.mobile.core.ModuleRegistry;
import com.grimtest.mobile.core.Setting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** End crystal and respawn anchor modules. */
final class Crystal {
    private Crystal() {
    }

    static void register(ModuleRegistry r) {
        r.register(new AutoCrystal());
        r.register(new AutoHitCrystal());
        r.register(new AutoTotem());
        r.register(new Anchor("anchor_macro", "Anchor Macro", "Place, charge and detonate an anchor", 1, false));
        r.register(new Anchor("double_anchor", "Double Anchor", "Two anchor cycles in a row", 2, false));
        r.register(new Anchor("safe_anchor", "Safe Anchor", "Glowstone shield, then charge and detonate", 1, true));
        r.register(new CrystalOptimizer());
        r.register(new AutoDrain());
    }

    /** Shared crystal helpers. */
    abstract static class CrystalBase extends ClientModule {
        protected final Setting.Num delay = num("delay", "Delay (ticks)", 2, 0, 10, 1);
        protected final Setting.Num maxSelf = num("max_self", "Max self damage", 8, 0, 40, 1);
        protected final Setting.Num minDamage = num("min_damage", "Min target damage", 4, 0, 40, 1);
        protected final Setting.Bool players = bool("players", "Target players", true);
        protected final Setting.Bool mobs = bool("mobs", "Target mobs", false);

        CrystalBase(String id, String name, String description) {
            super(id, name, Category.CRYSTAL, description);
            testEnvironmentOnly();
        }

        protected boolean safe(Vec3 center) {
            double self = Game.explosionDamage(mc.player, center, 6);
            return self <= maxSelf.val() && self < mc.player.getHealth() + mc.player.getAbsorptionAmount() - 1;
        }

        protected boolean breakCrystalNear(LivingEntity target) {
            EndCrystal best = null;
            double damage = minDamage.val();
            for (EndCrystal c : mc.level.getEntitiesOfClass(EndCrystal.class, target.getBoundingBox().inflate(6))) {
                double d = Game.explosionDamage(target, c.position(), 6);
                if (d >= damage && Game.inEntityReach(c) && safe(c.position())) {
                    best = c;
                    damage = d;
                }
            }
            if (best == null) return false;
            Game.look(best.getBoundingBox().getCenter());
            Game.attack(best);
            return true;
        }

        private boolean canHold(BlockPos base) {
            BlockState s = mc.level.getBlockState(base);
            if (!s.is(Blocks.OBSIDIAN) && !s.is(Blocks.BEDROCK)) return false;
            BlockPos above = base.above();
            return mc.level.getBlockState(above).isAir()
                    && mc.level.getEntities((Entity) null, new AABB(above).expandTowards(0, 1, 0)).isEmpty();
        }

        protected boolean placeCrystalNear(LivingEntity target) {
            BlockPos feet = target.blockPosition();
            BlockPos best = null;
            double damage = minDamage.val();
            for (BlockPos p : BlockPos.betweenClosed(feet.offset(-2, -2, -2), feet.offset(2, 1, 2))) {
                if (!Game.inReach(p) || !canHold(p)) continue;
                Vec3 center = Vec3.atBottomCenterOf(p.above());
                double d = Game.explosionDamage(target, center, 6);
                if (d >= damage && safe(center)) {
                    best = p.immutable();
                    damage = d;
                }
            }
            if (best == null || !Game.select(Items2.of(Items.END_CRYSTAL))) return false;
            Game.look(Vec3.atCenterOf(best).add(0, 0.5, 0));
            return Game.useOn(best, Direction.UP);
        }
    }

    static final class AutoCrystal extends CrystalBase {
        private final Setting.Num range = num("range", "Target range", 8, 3, 12, 0.5);
        private final Setting.Bool holding = bool("holding_only", "Only while holding crystal", true);
        private int cooldown;

        AutoCrystal() {
            super("auto_crystal", "AutoCrystal", "Places and breaks end crystals near a target");
        }

        @Override
        protected void tick() {
            if (busy() || cooldown-- > 0) return;
            if (holding.on() && !mc.player.getMainHandItem().is(Items.END_CRYSTAL)) return;
            LivingEntity target = Game.nearest(range.val(), players.on(), mobs.on(), 360);
            if (target == null) return;
            if (breakCrystalNear(target) || placeCrystalNear(target)) cooldown = delay.asInt();
        }
    }

    /** Hit a nearby opponent, place obsidian beside them, then loop crystals until they are out of range. */
    static final class AutoHitCrystal extends CrystalBase implements Listeners.Attack {
        private final Setting.Bool autoHit = bool("auto_hit", "Make the first hit", true);
        private final Setting.Num stopRange = num("stop_range", "Stop range", 6, 3, 10, 0.5);
        private LivingEntity target;
        private int cooldown;
        private int idle;
        private int slotBefore = -1;

        AutoHitCrystal() {
            super("auto_hit_crystal", "Auto Hit Crystal", "Hit, obsidian, then place and break crystals");
        }

        @Override
        public void onAttack(Entity e) {
            if (target == null && Game.isTarget(e, players.on(), mobs.on())) engage((LivingEntity) e);
        }

        private void engage(LivingEntity e) {
            target = e;
            idle = 0;
            cooldown = 2;
            slotBefore = Game.slot();
        }

        private void disengage() {
            target = null;
            if (slotBefore >= 0 && Game.ready()) Game.slot(slotBefore);
            slotBefore = -1;
        }

        @Override
        public void onDisable() {
            disengage();
            super.onDisable();
        }

        @Override
        protected void tick() {
            if (busy() || cooldown-- > 0) return;
            if (target == null) {
                if (!autoHit.on() || Game.charge() < 0.9f) return;
                LivingEntity near = Game.nearest(4, players.on(), mobs.on(), 120);
                if (near != null && Game.inEntityReach(near)) {
                    engage(near);
                    Game.look(near.getBoundingBox().getCenter());
                    Game.attack(near);
                }
                return;
            }
            if (!target.isAlive() || mc.player.distanceTo(target) > stopRange.val() || idle > 40) {
                disengage();
                return;
            }
            com.grimtest.mobile.client.GrimTestClient.setTarget(target);
            boolean acted = breakCrystalNear(target) || placeCrystalNear(target) || placeObsidian();
            idle = acted ? 0 : idle + 1;
            if (acted) cooldown = delay.asInt();
        }

        private boolean placeObsidian() {
            if (Game.hotbar(Items2.of(Items.OBSIDIAN)) < 0) return false;
            BlockPos feet = target.blockPosition();
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos floor = feet.relative(d).below();
                BlockPos base = Game.replaceable(floor) ? floor : floor.above();
                Vec3 center = Vec3.atBottomCenterOf(base.above());
                if (!Game.replaceable(base) || !mc.level.getBlockState(base.above()).isAir() || !Game.inReach(base)) continue;
                if (Game.explosionDamage(target, center, 6) < minDamage.val() || !safe(center)) continue;
                Game.select(Items2.of(Items.OBSIDIAN));
                if (Game.placeAt(base)) return true;
            }
            return false;
        }
    }

    static final class AutoTotem extends ClientModule {
        private final Setting.Num delay = num("delay", "Delay (ticks)", 1, 0, 20, 1);
        private final Setting.Num health = num("health", "Below health", 20, 1, 20, 1);
        private int waited;

        AutoTotem() {
            super("auto_totem", "Auto Totem", Category.CRYSTAL, "Keeps a totem in the offhand");
            testEnvironmentOnly();
        }

        @Override
        protected void tick() {
            if (mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING)
                    || mc.player.getHealth() + mc.player.getAbsorptionAmount() > health.val()) {
                waited = 0;
                return;
            }
            int slot = Game.backpack(Items2.of(Items.TOTEM_OF_UNDYING));
            if (slot < 0) slot = Game.hotbar(Items2.of(Items.TOTEM_OF_UNDYING));
            if (slot < 0 || waited++ < delay.asInt()) return;
            Game.swap(slot, 40);
            waited = 0;
        }
    }

    static final class Anchor extends ClientModule {
        private final Setting.Num delay = num("delay", "Step delay (ticks)", 2, 1, 10, 1);
        private final int cycles;
        private final boolean shield;

        Anchor(String id, String name, String description, int cycles, boolean shield) {
            super(id, name, Category.CRYSTAL, description);
            this.cycles = cycles;
            this.shield = shield;
            testEnvironmentOnly();
            macro(NO_KEY);
        }

        @Override
        public void onTrigger() {
            if (busy()) return;
            if (mc.level.dimension() == Level.NETHER) {
                Game.message("Anchors do not explode in the Nether");
                return;
            }
            if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
                Game.message("Aim at a block first");
                return;
            }
            if (Game.hotbar(Items2.of(Items.RESPAWN_ANCHOR)) < 0 || Game.hotbar(Items2.of(Items.GLOWSTONE)) < 0) {
                Game.message("Needs respawn anchor and glowstone in the hotbar");
                return;
            }
            boolean existing = mc.level.getBlockState(hit.getBlockPos()).is(Blocks.RESPAWN_ANCHOR);
            BlockPos pos = existing ? hit.getBlockPos() : hit.getBlockPos().relative(hit.getDirection());
            Macro macro = new Macro();
            int wait = delay.asInt();
            for (int i = 0; i < cycles; i++) {
                macro.then(i == 0 ? 0 : wait, () -> mc.level.getBlockState(pos).is(Blocks.RESPAWN_ANCHOR)
                        || Game.select(Items2.of(Items.RESPAWN_ANCHOR)) && Game.placeAt(pos));
                if (shield) macro.then(wait, () -> placeShield(pos));
                macro.then(wait, () -> Game.select(Items2.of(Items.GLOWSTONE)) && interact(pos));
                macro.then(wait, () -> Game.select(s -> !s.is(Items.GLOWSTONE)) && interact(pos));
            }
            start(macro);
        }

        private boolean interact(BlockPos pos) {
            Vec3 middle = Vec3.atCenterOf(pos);
            Vec3 away = middle.subtract(mc.player.getEyePosition()).multiply(1, 0, 1).normalize().scale(0.4);
            for (Vec3 point : new Vec3[]{middle, middle.add(0, 0.49, 0), middle.add(away.x, 0.49, away.z)}) {
                BlockHitResult ray = mc.level.clip(new ClipContext(mc.player.getEyePosition(), point,
                        ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
                if (ray.getType() == HitResult.Type.BLOCK && ray.getBlockPos().equals(pos)) {
                    Game.look(point);
                    return Game.useOn(pos, ray.getDirection());
                }
            }
            return false;
        }

        private boolean placeShield(BlockPos anchor) {
            Vec3 toPlayer = mc.player.position().subtract(Vec3.atBottomCenterOf(anchor));
            Direction d = Direction.getApproximateNearest(toPlayer.x, 0, toPlayer.z);
            BlockPos spot = anchor.relative(d);
            return !Game.replaceable(spot) || Game.select(Items2.of(Items.GLOWSTONE)) && Game.placeAt(spot);
        }
    }

    /** Removes an attacked crystal from the client at once so the next one can be placed. */
    static final class CrystalOptimizer extends ClientModule implements Listeners.Attack {
        private final List<EndCrystal> hit = new ArrayList<>();

        CrystalOptimizer() {
            super("crystal_optimizer", "Crystal Optimizer", Category.CRYSTAL, "Client-side removal of hit crystals");
            testEnvironmentOnly();
        }

        @Override
        public void onAttack(Entity e) {
            if (e instanceof EndCrystal c) hit.add(c);
        }

        @Override
        protected void tick() {
            hit.forEach(Entity::discard);
            hit.clear();
        }
    }

    /** When a target in cobweb pours water to escape, look at it and take it with an empty bucket. */
    static final class AutoDrain extends ClientModule {
        private final Setting.Bool cobweb = bool("cobweb_only", "Only if target is in cobweb", true);
        private final Setting.Num reaction = num("reaction", "Reaction (ticks)", 2, 0, 10, 1);
        private final Setting.Bool players = bool("players", "Watch players", true);
        private final Setting.Bool mobs = bool("mobs", "Watch mobs", false);

        private final Map<Integer, Integer> webbedUntil = new HashMap<>();
        private int now;

        AutoDrain() {
            super("auto_drain", "Auto Drain", Category.CRYSTAL, "Steals the water a webbed opponent places");
            testEnvironmentOnly();
        }

        @Override
        protected void tick() {
            now++;
            List<LivingEntity> nearby = Game.targets(7, players.on(), mobs.on());
            for (LivingEntity t : nearby) {
                if (inWeb(t)) webbedUntil.put(t.getId(), now + 60);
            }
            if (busy() || Game.hotbar(Items2.of(Items.BUCKET)) < 0) return;
            for (LivingEntity t : nearby) {
                BlockPos feet = t.blockPosition();
                if (cobweb.on() && webbedUntil.getOrDefault(t.getId(), 0) < now) continue;
                for (BlockPos p : BlockPos.betweenClosed(feet.offset(-2, -1, -2), feet.offset(2, 2, 2))) {
                    if (mc.level.getBlockState(p).is(Blocks.WATER) && mc.level.getFluidState(p).isSource() && visible(p)) {
                        BlockPos water = p.immutable();
                        start(new Macro().then(reaction.asInt(), () -> {
                            if (!visible(water) || !Game.select(Items2.of(Items.BUCKET))) return false;
                            Game.look(Vec3.atCenterOf(water));
                            return Game.use();
                        }).then(2, () -> true));
                        return;
                    }
                }
            }
        }

        private boolean inWeb(LivingEntity t) {
            for (BlockPos p : BlockPos.betweenClosed(t.blockPosition(), t.blockPosition().above())) {
                if (mc.level.getBlockState(p).is(Blocks.COBWEB)) return true;
            }
            // A target straddling two blocks can be caught by the web next to its feet position.
            for (Direction d : Direction.Plane.HORIZONTAL) {
                if (mc.level.getBlockState(t.blockPosition().relative(d)).is(Blocks.COBWEB)) return true;
            }
            return false;
        }

        private boolean visible(BlockPos water) {
            Vec3 center = Vec3.atCenterOf(water);
            if (mc.player.getEyePosition().distanceTo(center) > mc.player.blockInteractionRange()) return false;
            BlockHitResult ray = mc.level.clip(new ClipContext(mc.player.getEyePosition(), center,
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, mc.player));
            return ray.getType() == HitResult.Type.BLOCK && ray.getBlockPos().equals(water);
        }
    }
}

package com.grimtest.mobile.client.modules;

import com.grimtest.mobile.client.GrimTestClient;
import com.grimtest.mobile.client.util.Game;
import com.grimtest.mobile.client.util.Items2;
import com.grimtest.mobile.core.Category;
import com.grimtest.mobile.core.ModuleRegistry;
import com.grimtest.mobile.core.Setting;
import com.grimtest.mobile.core.math.Projectile;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Rendering modules, drawn with vanilla gizmos. */
final class Visuals {
    private Visuals() {
    }

    static void register(ModuleRegistry r) {
        r.register(new PlayerEsp());
        r.register(new StorageEsp());
        r.register(new NameTags());
        r.register(new TargetRenderer());
        r.register(new Trajectories());
        r.register(new Hitboxes());
        r.register(new Bridging());
    }

    /** The entity's box at its interpolated position, so it does not jitter between ticks. */
    private static AABB box(Entity e, float partial) {
        return e.getBoundingBox().move(e.getPosition(partial).subtract(e.position()));
    }

    abstract static class Visual extends ClientModule implements Listeners.Render {
        protected final Setting.Color color;
        protected final Setting.Num range = num("range", "Render distance", 64, 8, 160, 8);

        Visual(String id, String name, Category category, String description, int argb) {
            super(id, name, category, description);
            color = color("color", "Colour", argb);
            testEnvironmentOnly();
        }

        protected boolean near(Entity e) {
            return mc.player.distanceToSqr(e) <= range.val() * range.val();
        }
    }

    static final class PlayerEsp extends Visual {
        private final Setting.Bool fill = bool("fill", "Fill boxes", false);

        PlayerEsp() {
            super("player_esp", "Player ESP", Category.VISUALS, "Player boxes through walls", 0xFFB04DFF);
        }

        @Override
        public void onRender(float partial) {
            GizmoStyle style = fill.on()
                    ? GizmoStyle.strokeAndFill(color.argb(), 2, (color.argb() & 0x00FFFFFF) | 0x30000000)
                    : GizmoStyle.stroke(color.argb(), 2);
            for (Player p : mc.level.players()) {
                if (p != mc.player && near(p)) Gizmos.cuboid(box(p, partial), style).setAlwaysOnTop();
            }
        }
    }

    static final class StorageEsp extends Visual {
        private final Setting.Color ender = color("ender_color", "Ender chest colour", 0xFF33CCAA);
        private final Setting.Color shulker = color("shulker_color", "Shulker colour", 0xFFFF66CC);
        private final List<BlockEntity> found = new ArrayList<>();
        private int scanIn;

        StorageEsp() {
            super("storage_esp", "Storage ESP", Category.RENDER, "Chests, barrels and shulkers", 0xFFFFAA33);
        }

        @Override
        protected void tick() {
            if (scanIn-- > 0) return;
            scanIn = 40;
            found.clear();
            int chunks = Math.min((int) Math.ceil(range.val() / 16), mc.options.getEffectiveRenderDistance());
            int cx = mc.player.chunkPosition().x;
            int cz = mc.player.chunkPosition().z;
            for (int x = cx - chunks; x <= cx + chunks; x++) {
                for (int z = cz - chunks; z <= cz + chunks; z++) {
                    for (BlockEntity be : mc.level.getChunk(x, z).getBlockEntities().values()) {
                        if ((be instanceof ChestBlockEntity || be instanceof BarrelBlockEntity
                                || be instanceof EnderChestBlockEntity || be instanceof ShulkerBoxBlockEntity)
                                && be.getBlockPos().closerToCenterThan(mc.player.position(), range.val())) {
                            found.add(be);
                        }
                    }
                }
            }
        }

        @Override
        public void onRender(float partial) {
            for (BlockEntity be : found) {
                if (be.isRemoved()) continue;
                int c = be instanceof EnderChestBlockEntity ? ender.argb()
                        : be instanceof ShulkerBoxBlockEntity ? shulker.argb() : color.argb();
                Gizmos.cuboid(new AABB(be.getBlockPos()), GizmoStyle.stroke(c, 2)).setAlwaysOnTop();
            }
        }

        @Override
        public void onDisable() {
            found.clear();
            scanIn = 0;
            super.onDisable();
        }
    }

    static final class NameTags extends Visual {
        private final Setting.Num scale = num("scale", "Text scale", 0.6, 0.2, 2, 0.1);

        NameTags() {
            super("name_tags", "Name Tags", Category.VISUALS, "Name, health and distance through walls", 0xFFFFFFFF);
        }

        @Override
        public void onRender(float partial) {
            TextGizmo.Style style = TextGizmo.Style.forColorAndCentered(color.argb()).withScale((float) scale.val());
            for (Player p : mc.level.players()) {
                if (p == mc.player || !near(p)) continue;
                String text = String.format(Locale.ROOT, "%s  %.0f hp  %.0fm", p.getName().getString(),
                        p.getHealth() + p.getAbsorptionAmount(), mc.player.distanceTo(p));
                Gizmos.billboardText(text, p.getPosition(partial).add(0, p.getBbHeight() + 0.6, 0), style).setAlwaysOnTop();
            }
        }
    }

    static final class TargetRenderer extends Visual implements Listeners.Hud {
        TargetRenderer() {
            super("target_renderer", "Target Renderer", Category.VISUALS, "Marks the current combat target", 0xFFFF3377);
        }

        @Override
        public void onRender(float partial) {
            Entity t = GrimTestClient.target();
            if (t == null || !t.isAlive() || !near(t)) return;
            AABB b = box(t, partial);
            Gizmos.cuboid(b.inflate(0.05), GizmoStyle.stroke(color.argb(), 3)).setAlwaysOnTop();
            double phase = (System.currentTimeMillis() % 1500) / 1500.0;
            double y = b.minY + b.getYsize() * (phase < 0.5 ? phase * 2 : 2 - phase * 2);
            Gizmos.circle(new Vec3((b.minX + b.maxX) / 2, y, (b.minZ + b.maxZ) / 2), 0.6f,
                    GizmoStyle.stroke(color.argb(), 2)).setAlwaysOnTop();
        }

        @Override
        public String hudLine() {
            Entity t = GrimTestClient.target();
            if (!(t instanceof LivingEntity l)) return null;
            return String.format(Locale.ROOT, "%s %.1f hp", l.getName().getString(), l.getHealth());
        }
    }

    static final class Trajectories extends Visual {
        Trajectories() {
            super("trajectories", "Trajectories", Category.RENDER, "Predicted path of held projectiles", 0xFF55FFFF);
        }

        private Projectile held(ItemStack s) {
            if (s.is(Items.ENDER_PEARL)) return Projectile.PEARL;
            if (s.is(Items.SNOWBALL) || s.is(Items.EGG)) return Projectile.SNOWBALL;
            if (s.is(Items.SPLASH_POTION) || s.is(Items.LINGERING_POTION)) return Projectile.SPLASH;
            if (s.is(Items.EXPERIENCE_BOTTLE)) return Projectile.XP_BOTTLE;
            if (s.is(Items.WIND_CHARGE)) return Projectile.WIND_CHARGE;
            if (CrossbowItem.isCharged(s)) return Projectile.CROSSBOW;
            if (s.is(Items.BOW)) return Projectile.bow(mc.player.isUsingItem() ? mc.player.getTicksUsingItem() : 20);
            return null;
        }

        @Override
        public void onRender(float partial) {
            Projectile p = held(mc.player.getMainHandItem());
            if (p == null) return;
            float yaw = (float) Math.toRadians(mc.player.getViewYRot(partial));
            float pitch = mc.player.getViewXRot(partial);
            double flat = Math.cos(Math.toRadians(pitch));
            Vec3 v = new Vec3(-Math.sin(yaw) * flat, -Math.sin(Math.toRadians(pitch + p.pitchOffset())),
                    Math.cos(yaw) * flat).normalize().scale(p.speed());
            Vec3 eye = mc.player.getEyePosition(partial).add(0, -0.1, 0);
            double[] s = {eye.x, eye.y, eye.z, v.x, v.y, v.z};
            Vec3 from = eye;
            for (int i = 0; i < 80; i++) {
                p.step(s);
                Vec3 to = new Vec3(s[0], s[1], s[2]);
                if (from.distanceToSqr(eye) > range.val() * range.val()) return;
                BlockHitResult hit = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, mc.player));
                if (hit.getType() != HitResult.Type.MISS) {
                    Gizmos.line(from, hit.getLocation(), color.argb(), 2);
                    Vec3 end = hit.getLocation();
                    Gizmos.cuboid(new AABB(end, end).inflate(0.15), GizmoStyle.stroke(color.argb(), 3)).setAlwaysOnTop();
                    return;
                }
                // Skip the first segment so the line does not cover the crosshair.
                if (i > 0) Gizmos.line(from, to, color.argb(), 2);
                from = to;
            }
        }
    }

    static final class Hitboxes extends Visual {
        private final Setting.Bool look = bool("look_line", "Show view direction", true);

        Hitboxes() {
            super("hitbox_visualizer", "Hitbox Visualizer", Category.RENDER, "Living entity hitboxes", 0xFF66FF66);
        }

        @Override
        public void onRender(float partial) {
            for (LivingEntity e : mc.level.getEntitiesOfClass(LivingEntity.class,
                    mc.player.getBoundingBox().inflate(Math.min(range.val(), 32)), e -> e != mc.player)) {
                Gizmos.cuboid(box(e, partial), GizmoStyle.stroke(color.argb(), 1));
                if (look.on()) {
                    Vec3 eye = e.getEyePosition(partial);
                    Gizmos.line(eye, eye.add(e.getViewVector(partial)), 0xFF3399FF, 2);
                }
            }
        }
    }

    /** Outlines the block you should fill next and can crouch for you at an edge. */
    static final class Bridging extends Visual {
        private final Setting.Bool edgeSneak = bool("edge_sneak", "Auto sneak at edges", false);
        private BlockPos next;
        private boolean sneaking;

        Bridging() {
            super("bridging_helper", "Bridging Helpers", Category.WORLD, "Shows where to place; optional edge sneak", 0xFFFFFF55);
        }

        @Override
        protected void tick() {
            Vec3 ahead = Vec3.directionFromRotation(0, mc.player.getYRot()).scale(-0.35);
            BlockPos under = BlockPos.containing(mc.player.position().add(ahead).add(0, -0.6, 0));
            next = Game.replaceable(under) ? under : null;
            boolean edge = edgeSneak.on() && mc.player.onGround()
                    && mc.level.noCollision(mc.player, mc.player.getBoundingBox().deflate(0.25, 0, 0.25).move(0, -0.6, 0));
            if (edge) {
                mc.options.keyShift.setDown(true);
                sneaking = true;
            } else if (sneaking) {
                release();
            }
        }

        private void release() {
            sneaking = false;
            KeyMapping.setAll();
        }

        @Override
        public void onRender(float partial) {
            if (next != null) Gizmos.cuboid(new AABB(next), GizmoStyle.stroke(color.argb(), 2)).setAlwaysOnTop();
        }

        @Override
        public void onDisable() {
            next = null;
            if (sneaking) release();
            super.onDisable();
        }
    }
}

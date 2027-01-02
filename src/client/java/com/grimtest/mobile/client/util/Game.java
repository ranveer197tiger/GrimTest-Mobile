package com.grimtest.mobile.client.util;

import com.grimtest.mobile.client.GrimTestClient;
import com.grimtest.mobile.client.modules.Listeners;
import com.grimtest.mobile.core.math.CombatMath;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.Predicate;

/** Small wrappers over vanilla interactions. Slots are always searched, never assumed. */
public final class Game {
    private static final Minecraft mc = Minecraft.getInstance();

    private Game() {
    }

    public static boolean ready() {
        return mc.player != null && mc.level != null && mc.gameMode != null && mc.player.isAlive();
    }

    public static boolean screenOpen() {
        return mc.screen != null;
    }

    public static void message(String text) {
        if (mc.player != null) mc.player.displayClientMessage(Component.literal("[GrimTest] " + text), false);
    }

    public static int slot() {
        return mc.player.getInventory().getSelectedSlot();
    }

    public static void slot(int hotbar) {
        if (hotbar >= 0 && hotbar < 9) mc.player.getInventory().setSelectedSlot(hotbar);
    }

    public static ItemStack stack(int inventorySlot) {
        return mc.player.getInventory().getItem(inventorySlot);
    }

    /** Prefers the held slot, then the rest of the hotbar; -1 when absent. */
    public static int hotbar(Predicate<ItemStack> match) {
        if (match.test(mc.player.getMainHandItem())) return slot();
        for (int i = 0; i < 9; i++) {
            if (match.test(stack(i))) return i;
        }
        return -1;
    }

    /** Main inventory only (9..35); -1 when absent. */
    public static int backpack(Predicate<ItemStack> match) {
        for (int i = 9; i < 36; i++) {
            if (match.test(stack(i))) return i;
        }
        return -1;
    }

    public static boolean select(Predicate<ItemStack> match) {
        int i = hotbar(match);
        if (i < 0) return false;
        slot(i);
        return true;
    }

    /** Swaps an inventory slot with a hotbar slot (0..8) or the offhand (button 40). */
    public static void swap(int inventorySlot, int button) {
        int menuSlot = inventorySlot < 9 ? 36 + inventorySlot : inventorySlot;
        mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId, menuSlot, button, ClickType.SWAP, mc.player);
    }

    public static boolean use() {
        InteractionResult result = mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
        if (result.consumesAction()) mc.player.swing(InteractionHand.MAIN_HAND);
        return result.consumesAction();
    }

    public static boolean useOn(BlockPos pos, Direction face) {
        Vec3 point = Vec3.atCenterOf(pos).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        InteractionResult result = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(point, face, pos, false));
        if (result.consumesAction()) mc.player.swing(InteractionHand.MAIN_HAND);
        return result.consumesAction();
    }

    /** Places the held block into target by clicking a neighbouring block. */
    public static boolean placeAt(BlockPos target) {
        if (!replaceable(target) || occupied(target)) return false;
        for (Direction d : new Direction[]{Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.UP}) {
            BlockPos neighbour = target.relative(d);
            if (!replaceable(neighbour) && inReach(neighbour)) {
                look(Vec3.atCenterOf(neighbour).add(-d.getStepX() * 0.5, -d.getStepY() * 0.5, -d.getStepZ() * 0.5));
                return useOn(neighbour, d.getOpposite());
            }
        }
        return false;
    }

    public static boolean replaceable(BlockPos pos) {
        return mc.level.getBlockState(pos).canBeReplaced();
    }

    public static boolean occupied(BlockPos pos) {
        return !mc.level.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty();
    }

    public static boolean inReach(BlockPos pos) {
        double reach = mc.player.blockInteractionRange();
        return new AABB(pos).distanceToSqr(mc.player.getEyePosition()) <= reach * reach;
    }

    public static void look(Vec3 point) {
        Vec3 d = point.subtract(mc.player.getEyePosition());
        rotate(CombatMath.yawTo(d.x, d.z), CombatMath.pitchTo(d.x, d.y, d.z));
    }

    /** Rotates the real camera; nothing is hidden from the person playing. */
    public static void rotate(float yaw, float pitch) {
        mc.player.setYRot(mc.player.getYRot() + CombatMath.wrap(yaw - mc.player.getYRot()));
        mc.player.setXRot(Math.max(-90, Math.min(90, pitch)));
    }

    /** Eye to nearest point of the hitbox, the distance reach is measured by. */
    public static double reachTo(Entity e) {
        return Math.sqrt(e.getBoundingBox().distanceToSqr(mc.player.getEyePosition()));
    }

    public static boolean inEntityReach(Entity e) {
        return reachTo(e) <= mc.player.entityInteractionRange();
    }

    public static double angleTo(Entity e) {
        Vec3 d = e.getBoundingBox().getCenter().subtract(mc.player.getEyePosition());
        double yaw = CombatMath.wrap(CombatMath.yawTo(d.x, d.z) - mc.player.getYRot());
        double pitch = CombatMath.pitchTo(d.x, d.y, d.z) - mc.player.getXRot();
        return Math.hypot(yaw, pitch);
    }

    public static boolean isTarget(Entity e, boolean players, boolean mobs) {
        if (e == mc.player || !(e instanceof LivingEntity living) || !living.isAlive()) return false;
        if (e instanceof Player p) return players && !p.isSpectator() && !p.isCreative();
        return mobs && e instanceof Mob;
    }

    public static List<LivingEntity> targets(double range, boolean players, boolean mobs) {
        return mc.level.getEntitiesOfClass(LivingEntity.class, mc.player.getBoundingBox().inflate(range),
                e -> isTarget(e, players, mobs) && mc.player.distanceTo(e) <= range);
    }

    public static LivingEntity nearest(double range, boolean players, boolean mobs, double fov) {
        LivingEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (LivingEntity e : targets(range, players, mobs)) {
            double d = mc.player.distanceToSqr(e);
            if (d < bestDistance && (fov >= 360 || angleTo(e) <= fov / 2)) {
                best = e;
                bestDistance = d;
            }
        }
        if (best != null) GrimTestClient.setTarget(best);
        return best;
    }

    /** Attack with the usual pre-attack listeners, exactly one packet, no timing tricks. */
    public static void attack(Entity target) {
        GrimTestClient.registry().dispatch(Listeners.Attack.class, l -> l.onAttack(target));
        mc.gameMode.attack(mc.player, target);
        mc.player.swing(InteractionHand.MAIN_HAND);
        GrimTestClient.setTarget(target);
    }

    public static float charge() {
        return mc.player.getAttackStrengthScale(0.5f);
    }

    /** Estimated damage actually taken, counting difficulty and visible defences. */
    public static double explosionDamage(LivingEntity e, Vec3 center, double power) {
        double distance = Math.sqrt(e.distanceToSqr(center));
        if (distance > power * 2) return 0;
        double damage = CombatMath.explosionDamage(distance, ServerExplosion.getSeenPercent(center, e), power);
        if (e instanceof Player) {
            damage = switch (mc.level.getDifficulty()) {
                case PEACEFUL -> 0;
                case EASY -> Math.min(damage / 2 + 1, damage);
                case NORMAL -> damage;
                case HARD -> damage * 1.5;
            };
        }
        int epf = 0;
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            for (var enchantment : e.getItemBySlot(slot).getEnchantments().entrySet()) {
                String id = enchantment.getKey().getRegisteredName();
                if (id.equals("minecraft:protection")) epf += enchantment.getIntValue();
                if (id.equals("minecraft:blast_protection")) epf += 2 * enchantment.getIntValue();
            }
        }
        int resistance = 0;
        for (var effect : e.getActiveEffects()) {
            if (effect.getEffect().getRegisteredName().equals("minecraft:resistance")) resistance = effect.getAmplifier() + 1;
        }
        return CombatMath.afterDefences(damage, e.getArmorValue(), e.getAttributeValue(Attributes.ARMOR_TOUGHNESS), epf, resistance);
    }
}

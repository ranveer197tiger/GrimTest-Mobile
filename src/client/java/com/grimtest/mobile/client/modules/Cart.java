package com.grimtest.mobile.client.modules;

import com.grimtest.mobile.client.util.Game;
import com.grimtest.mobile.client.util.Items2;
import com.grimtest.mobile.client.util.Macro;
import com.grimtest.mobile.core.Category;
import com.grimtest.mobile.core.ModuleRegistry;
import com.grimtest.mobile.core.Setting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** TNT minecart modules. */
final class Cart {
    private Cart() {
    }

    static void register(ModuleRegistry r) {
        r.register(new AutoCart());
        r.register(new CartAura());
        r.register(new XbowCart());
        r.register(new CartRefill());
        r.register(new AutoCartBow());
    }

    private static boolean rail(ItemStack s) {
        return s.is(Items.RAIL) || s.is(Items.POWERED_RAIL) || s.is(Items.DETECTOR_RAIL) || s.is(Items.ACTIVATOR_RAIL);
    }

    abstract static class CartBase extends ClientModule {
        CartBase(String id, String name, String description) {
            this(id, name, Category.COMBAT, description);
        }

        CartBase(String id, String name, Category category, String description) {
            super(id, name, category, description);
            testEnvironmentOnly();
        }

        protected boolean hasKit() {
            return Game.hotbar(Cart::rail) >= 0 && Game.hotbar(Items2.of(Items.TNT_MINECART)) >= 0;
        }

        /** The block space a rail should go in, from the crosshair; null with a message otherwise. */
        protected BlockPos aimed() {
            if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
                Game.message("Aim at the ground first");
                return null;
            }
            BlockPos at = hit.getBlockPos();
            return mc.level.getBlockState(at).getBlock() instanceof BaseRailBlock ? at : at.relative(hit.getDirection());
        }

        protected boolean isRail(BlockPos p) {
            return mc.level.getBlockState(p).getBlock() instanceof BaseRailBlock;
        }

        protected boolean canRail(BlockPos p) {
            return isRail(p) || Game.replaceable(p) && Game.inReach(p)
                    && mc.level.getBlockState(p.below()).isFaceSturdy(mc.level, p.below(), Direction.UP);
        }

        protected boolean cartAt(BlockPos p) {
            return !mc.level.getEntitiesOfClass(AbstractMinecart.class, new AABB(p)).isEmpty();
        }

        /** Rail, then TNT minecart on it. */
        protected Macro railAndCart(BlockPos p, int delay) {
            return new Macro()
                    .now(() -> {
                        if (isRail(p)) return true;
                        if (!canRail(p) || !Game.select(Cart::rail)) return false;
                        Game.look(Vec3.atBottomCenterOf(p));
                        return Game.useOn(p.below(), Direction.UP);
                    })
                    .then(delay, () -> {
                        if (!isRail(p) || !Game.select(Items2.of(Items.TNT_MINECART))) return false;
                        Game.look(Vec3.atBottomCenterOf(p).add(0, 0.1, 0));
                        return Game.useOn(p, Direction.UP);
                    });
        }
    }

    static final class AutoCart extends CartBase {
        private final Setting.Num delay = num("delay", "Step delay (ticks)", 2, 1, 10, 1);

        AutoCart() {
            super("auto_cart", "Auto Cart", "Rail and TNT minecart where you look");
            macro(NO_KEY);
        }

        @Override
        public void onTrigger() {
            if (busy()) return;
            if (!hasKit()) {
                Game.message("Needs rails and a TNT minecart in the hotbar");
                return;
            }
            BlockPos p = aimed();
            if (p != null) start(railAndCart(p, delay.asInt()).then(1, () -> true));
        }
    }

    static final class CartAura extends CartBase {
        private final Setting.Num range = num("range", "Target range", 4, 2, 5, 0.5);
        private final Setting.Num interval = num("interval", "Interval (ticks)", 10, 4, 60, 1);
        private final Setting.Bool players = bool("players", "Target players", true);
        private final Setting.Bool mobs = bool("mobs", "Target mobs", false);
        private int cooldown;

        CartAura() {
            super("cart_aura", "Cart Aura", "Places rail and TNT minecart at a target's feet");
        }

        @Override
        protected void tick() {
            if (busy() || cooldown-- > 0 || !hasKit()) return;
            LivingEntity t = Game.nearest(range.val(), players.on(), mobs.on(), 360);
            if (t == null) return;
            BlockPos p = t.blockPosition();
            if (canRail(p) && !cartAt(p) && Game.inReach(p)) {
                cooldown = interval.asInt();
                start(railAndCart(p, 2).then(1, () -> true));
            }
        }
    }

    static final class XbowCart extends CartBase {
        private final Setting.Num delay = num("delay", "Step delay (ticks)", 2, 1, 10, 1);

        XbowCart() {
            super("xbow_cart", "Xbow Cart", "Rail, cart, fire, then a loaded crossbow through it");
            macro(NO_KEY);
        }

        @Override
        public void onTrigger() {
            if (busy()) return;
            if (!hasKit() || Game.hotbar(Items2.of(Items.FLINT_AND_STEEL)) < 0 || Game.hotbar(CrossbowItem::isCharged) < 0) {
                Game.message("Needs rails, TNT minecart, flint and steel and a LOADED crossbow");
                return;
            }
            BlockPos p = aimed();
            if (p == null) return;
            Vec3 toPlayer = mc.player.position().subtract(Vec3.atBottomCenterOf(p));
            BlockPos fire = p.relative(Direction.getApproximateNearest(toPlayer.x, 0, toPlayer.z));
            int wait = delay.asInt();
            start(railAndCart(p, wait)
                    .then(wait, () -> {
                        if (!Game.select(Items2.of(Items.FLINT_AND_STEEL)) || !Game.replaceable(fire)) return false;
                        Game.look(Vec3.atBottomCenterOf(fire));
                        return Game.useOn(fire.below(), Direction.UP);
                    })
                    .then(wait, () -> {
                        if (!Game.select(CrossbowItem::isCharged)) return false;
                        Game.look(Vec3.atBottomCenterOf(p).add(0, 0.35, 0));
                        return Game.use();
                    })
                    .then(1, () -> true));
        }
    }

    /** Moves rails and TNT minecarts from the backpack into empty hotbar slots. */
    static final class CartRefill extends CartBase {
        private final Setting.Num carts = num("carts", "Carts to keep", 2, 1, 6, 1);
        private final Setting.Num delay = num("delay", "Delay (ticks)", 3, 1, 20, 1);
        private int cooldown;

        CartRefill() {
            super("cart_refill", "Cart Refill", Category.UTILITY, "Keeps carts and rails in the hotbar");
        }

        @Override
        protected void tick() {
            if (busy() || cooldown-- > 0) return;
            int held = 0;
            for (int i = 0; i < 9; i++) {
                if (Game.stack(i).is(Items.TNT_MINECART)) held++;
            }
            boolean moved = held < carts.asInt() && refill(Game.backpack(Items2.of(Items.TNT_MINECART)));
            if (!moved && Game.hotbar(Cart::rail) < 0) moved = refill(Game.backpack(Cart::rail));
            if (moved) cooldown = delay.asInt();
        }

        private boolean refill(int from) {
            if (from < 0) return false;
            for (int i = 0; i < 9; i++) {
                if (Game.stack(i).isEmpty()) {
                    Game.swap(from, i);
                    return true;
                }
            }
            return false;
        }
    }

    static final class AutoCartBow extends CartBase {
        private final Setting.Num draw = num("draw", "Bow draw (ticks)", 6, 3, 20, 1);

        AutoCartBow() {
            super("auto_cart_bow", "Auto Cart Bow", "Rail, cart, then a flame arrow into it");
            macro(NO_KEY);
        }

        @Override
        public void onTrigger() {
            if (busy()) return;
            if (!hasKit() || Game.hotbar(Items2.of(Items.BOW)) < 0) {
                Game.message("Needs rails, TNT minecart and a bow (Flame) in the hotbar");
                return;
            }
            BlockPos p = aimed();
            if (p == null) return;
            Vec3 aim = Vec3.atBottomCenterOf(p).add(0, 0.4, 0);
            start(railAndCart(p, 2)
                    .then(2, () -> {
                        if (!Game.select(Items2.of(Items.BOW))) return false;
                        Game.look(aim);
                        mc.options.keyUse.setDown(true);
                        mc.gameMode.useItem(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND);
                        return true;
                    })
                    .then(draw.asInt(), () -> {
                        Game.look(aim);
                        mc.options.keyUse.setDown(false);
                        return true;
                    })
                    .then(2, () -> true)
                    .cleanup(() -> mc.options.keyUse.setDown(false)));
        }
    }
}

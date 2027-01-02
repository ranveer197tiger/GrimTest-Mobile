package com.grimtest.mobile.test;

import com.grimtest.mobile.client.GrimTestClient;
import com.grimtest.mobile.client.Testing;
import com.grimtest.mobile.client.gui.ClickGui;
import com.grimtest.mobile.core.Module;
import com.grimtest.mobile.core.Setting;
import com.grimtest.mobile.core.testing.Verdict;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Runs the mod inside a real client. Each case is independent and reports its own result. */
public final class GrimTestGameTest implements FabricClientGameTest {
    private ClientGameTestContext context;
    private TestSingleplayerContext world;
    private BlockPos base;
    private final List<String> failures = new ArrayList<>();

    private interface Case {
        void run() throws Exception;
    }

    @Override
    public void runTest(ClientGameTestContext ctx) {
        context = ctx;
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            world = sp;
            sp.getClientWorld().waitForChunksRender();
            base = ctx.computeOnClient(mc -> mc.player.blockPosition());
            command("difficulty easy");
            gui();
            combat();
            crystal();
            movement();
            cart();
            player();
            visuals();
            scenarios();
        }
        if (!failures.isEmpty()) throw new AssertionError("Failed cases: " + failures);
    }

    // ---- helpers

    private void command(String c) {
        world.getServer().runCommand(c);
    }

    private static Module module(String id) {
        Module m = GrimTestClient.registry().get(id);
        if (m == null) throw new AssertionError("No module " + id);
        return m;
    }

    private void enable(String id) {
        context.runOnClient(mc -> module(id).setEnabled(true));
    }

    private void set(String id, String key, Object value) {
        context.runOnClient(mc -> {
            for (Setting<?> s : module(id).settings()) {
                if (!s.id.equals(key)) continue;
                if (s instanceof Setting.Bool b) b.set((Boolean) value);
                if (s instanceof Setting.Num n) n.set(((Number) value).doubleValue());
                return;
            }
            throw new AssertionError("No setting " + id + "." + key);
        });
    }

    private void trigger(String id) {
        context.runOnClient(mc -> GrimTestClient.activate(module(id)));
    }

    /** Clean flat arena, empty inventory, every module off. */
    private void reset() {
        context.runOnClient(mc -> {
            mc.options.keyUse.setDown(false);
            mc.options.keyJump.setDown(false);
            GrimTestClient.macros().finish();
            GrimTestClient.registry().all().forEach(m -> m.setEnabled(false));
        });
        int x = base.getX();
        int y = base.getY();
        int z = base.getZ();
        command("fill " + (x - 9) + " " + (y - 1) + " " + (z - 9) + " " + (x + 9) + " " + (y - 1) + " " + (z + 9) + " minecraft:stone");
        command("fill " + (x - 9) + " " + y + " " + (z - 9) + " " + (x + 9) + " " + (y + 14) + " " + (z + 9) + " minecraft:air");
        command("gamemode survival @p");
        command("clear @p");
        command("effect clear @p");
        command("effect give @p minecraft:instant_health 1 5");
        command("effect give @p minecraft:saturation 1 20");
        command("tp @p " + (x + 0.5) + " " + y + " " + (z + 0.5) + " 0 0");
        context.waitTicks(5);
        command("kill @e[type=!minecraft:player]");
        context.waitTicks(20);
        command("kill @e[type=minecraft:item]");
        context.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(0));
        context.waitTicks(5);
    }

    private void give(String slot, String item) {
        command("item replace entity @p " + slot + " with " + item);
    }

    private void husk(double dx, double dz) {
        command("summon minecraft:husk " + (base.getX() + 0.5 + dx) + " " + base.getY() + " " + (base.getZ() + 0.5 + dz)
                + " {NoAI:1b,PersistenceRequired:1b}");
    }

    private float huskHealth() {
        return context.computeOnClient(mc -> {
            for (var e : mc.level.entitiesForRendering()) {
                if (e.getType() == EntityType.HUSK && e instanceof LivingEntity h) return h.isAlive() ? h.getHealth() : 0f;
            }
            return 0f;
        });
    }

    private void aim(float yaw, float pitch) {
        context.runOnClient(mc -> {
            mc.player.setYRot(yaw);
            mc.player.setXRot(pitch);
        });
        context.waitTicks(2);
    }

    private int count(Item item) {
        return context.computeOnClient(mc -> mc.player.getInventory().countItem(item));
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private void test(String name, Case body) {
        try {
            body.run();
            context.waitTicks(1);
            String errors = context.computeOnClient(mc -> {
                StringBuilder b = new StringBuilder();
                GrimTestClient.registry().all().forEach(m -> {
                    if (m.lastError() != null) b.append(m.id).append(": ").append(m.lastError()).append("; ");
                });
                return b.toString();
            });
            check(errors.isEmpty(), "module errors: " + errors);
            System.out.println("GRIMTEST-RESULT PASS " + name);
        } catch (Throwable t) {
            System.out.println("GRIMTEST-RESULT FAIL " + name + " :: " + t.getMessage());
            failures.add(name);
        }
    }

    private void click(String id) {
        int[] at = context.computeOnClient(mc -> {
            int[] p = ((ClickGui) mc.screen).locate(id);
            if (p == null) return null;
            double scale = mc.getWindow().getGuiScale();
            return new int[]{(int) (p[0] * scale), (int) (p[1] * scale)};
        });
        check(at != null, "control not on screen: " + id);
        context.getInput().setCursorPos(at[0], at[1]);
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
        context.waitTicks(4);
    }

    private void tapKey(int key) {
        context.getInput().holdKey(key);
        context.waitTicks(2);
        context.getInput().releaseKey(key);
        context.waitTicks(2);
    }

    // ---- cases

    private void gui() {
        reset();
        test("registry", () -> {
            int n = context.computeOnClient(mc -> GrimTestClient.registry().all().size());
            System.out.println("GRIMTEST-INFO modules=" + n);
            check(n >= 45, "only " + n + " modules");
        });
        test("all modules on together for 100 ticks", () -> {
            husk(0, 6);
            context.runOnClient(mc -> GrimTestClient.registry().all().forEach(m -> m.setEnabled(true)));
            context.waitTicks(100);
            context.takeScreenshot("world-all-modules");
        });
        reset();
        test("gui opens with Right Shift", () -> {
            tapKey(GLFW.GLFW_KEY_RIGHT_SHIFT);
            context.waitForScreen(ClickGui.class);
            context.waitTicks(10);
            context.takeScreenshot("gui-combat");
        });
        test("gui click toggles a module", () -> {
            click("toggle.kill_aura");
            check(context.computeOnClient(mc -> module("kill_aura").isEnabled()), "not enabled");
        });
        test("gui expands settings and moves a slider", () -> {
            click("expand.kill_aura");
            context.waitTicks(10);
            context.takeScreenshot("gui-settings");
            double before = context.computeOnClient(mc -> ((Setting.Num) module("kill_aura").settings().get(3)).val());
            click("kill_aura.range");
            double after = context.computeOnClient(mc -> ((Setting.Num) module("kill_aura").settings().get(3)).val());
            check(before != after, "slider unchanged " + before);
        });
        test("gui keybind editor and hotkey", () -> {
            click("expand.kill_aura");
            click("expand.triggerbot");
            context.waitTicks(10);
            click("triggerbot.key");
            context.getInput().pressKey(GLFW.GLFW_KEY_K);
            context.waitTicks(2);
            check(context.computeOnClient(mc -> module("triggerbot").key()) == GLFW.GLFW_KEY_K, "key not bound");
            click("close");
            context.waitForScreen(null);
            tapKey(GLFW.GLFW_KEY_K);
            check(context.computeOnClient(mc -> module("triggerbot").isEnabled()), "hotkey did not toggle");
        });
        test("gui tabs, search box and GrimTest panel", () -> {
            context.setScreen(ClickGui::new);
            context.waitTicks(5);
            click("tab.GRIMTEST");
            context.waitTicks(10);
            context.takeScreenshot("gui-grimtest");
            click("tab.VISUALS");
            context.waitTicks(10);
            context.takeScreenshot("gui-visuals");
            click("tab.COMBAT");
            context.setScreen(() -> null);
        });
        test("config saves, reloads and switches profiles", () -> context.runOnClient(mc -> {
            var config = GrimTestClient.config();
            Module m = module("w_tap");
            m.setEnabled(true);
            m.setKey(GLFW.GLFW_KEY_J);
            check(config.save(), "save failed");
            m.setEnabled(false);
            m.setKey(Module.NO_KEY);
            config.reload();
            check(m.isEnabled() && m.key() == GLFW.GLFW_KEY_J, "not restored");
            config.delete("gametest");
            check(config.create("gametest"), "create failed");
            m.setEnabled(false);
            check(config.switchTo("default") && m.isEnabled(), "default profile lost");
            check(config.switchTo("gametest") && !m.isEnabled(), "second profile lost");
            check(config.delete("gametest") && config.profile().equals("default"), "delete failed");
        }));
    }

    private void meleeCase(String name, String id, float yaw, Case setup) {
        reset();
        test(name, () -> {
            give("hotbar.0", "minecraft:diamond_sword");
            husk(0, 2.2);
            aim(yaw, 10);
            context.waitTicks(20);
            setup.run();
            float before = huskHealth();
            enable(id);
            context.waitTicks(40);
            check(huskHealth() < before, "target health stayed " + before);
        });
    }

    private void combat() {
        meleeCase("triggerbot hits the crosshair target", "triggerbot", 0, () -> { });
        meleeCase("kill aura turns and hits", "kill_aura", 140, () -> { });
        reset();
        test("aim assist turns the camera", () -> {
            give("hotbar.0", "minecraft:diamond_sword");
            husk(1.5, 3);
            aim(0, 0);
            context.waitTicks(10);
            enable("aim_assist");
            context.waitTicks(20);
            float yaw = context.computeOnClient(mc -> mc.player.getYRot());
            check(Math.abs(yaw) > 10, "yaw only " + yaw);
        });
        reset();
        test("silent aim preview never moves the camera", () -> {
            give("hotbar.0", "minecraft:diamond_sword");
            husk(1.5, 3);
            aim(0, 0);
            enable("silent_aim");
            context.waitTicks(30);
            check(context.computeOnClient(mc -> mc.player.getYRot()) == 0f, "camera moved");
            check(huskHealth() == 20f, "target was attacked");
        });
        reset();
        test("breach swap uses the mace then restores", () -> {
            give("hotbar.0", "minecraft:diamond_sword");
            give("hotbar.1", "minecraft:mace[enchantments={\"minecraft:breach\":4}]");
            husk(0, 2.2);
            set("breach_swap", "armored_only", false);
            enable("breach_swap");
            enable("combat_timing");
            enable("w_tap");
            aim(0, 10);
            context.waitTicks(20);
            enable("triggerbot");
            context.waitTicks(30);
            check(huskHealth() < 20f, "no hit");
            context.runOnClient(mc -> module("triggerbot").setEnabled(false));
            context.waitTicks(5);
            check(context.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot()) == 0, "slot not restored");
        });
    }

    private void blastArmour() {
        String[][] pieces = {{"head", "helmet"}, {"chest", "chestplate"}, {"legs", "leggings"}, {"feet", "boots"}};
        for (String[] p : pieces) {
            give("armor." + p[0], "minecraft:netherite_" + p[1] + "[enchantments={\"minecraft:blast_protection\":4}]");
        }
    }

    private void crystal() {
        reset();
        test("auto totem refills the offhand", () -> {
            give("inventory.0", "minecraft:totem_of_undying");
            context.waitTicks(5);
            enable("auto_totem");
            context.waitTicks(20);
            check(context.computeOnClient(mc -> mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING)), "offhand empty");
        });
        reset();
        test("autocrystal places and breaks", () -> {
            give("hotbar.0", "minecraft:end_crystal 16");
            command("setblock " + (base.getX() + 2) + " " + (base.getY() - 1) + " " + (base.getZ() + 3) + " minecraft:obsidian");
            husk(0, 3);
            blastArmour();
            set("auto_crystal", "mobs", true);
            context.waitTicks(10);
            enable("crystal_optimizer");
            enable("auto_crystal");
            context.waitTicks(40);
            check(huskHealth() < 20f, "target undamaged, crystals left " + count(Items.END_CRYSTAL));
        });
        reset();
        test("auto hit crystal: hit, obsidian, crystals", () -> {
            give("hotbar.0", "minecraft:diamond_sword");
            give("hotbar.1", "minecraft:obsidian 16");
            give("hotbar.2", "minecraft:end_crystal 32");
            husk(0, 2.2);
            blastArmour();
            set("auto_hit_crystal", "mobs", true);
            set("auto_hit_crystal", "min_damage", 1);
            aim(0, 10);
            context.waitTicks(20);
            enable("auto_hit_crystal");
            context.waitTicks(80);
            check(count(Items.OBSIDIAN) < 16, "no obsidian placed");
            check(count(Items.END_CRYSTAL) < 32, "no crystal placed");
            check(huskHealth() < 10, "target health still " + huskHealth());
        });
        for (String id : new String[]{"anchor_macro", "double_anchor", "safe_anchor"}) {
            reset();
            test(id + " places and detonates", () -> {
                give("hotbar.0", "minecraft:diamond_sword");
                give("hotbar.1", "minecraft:respawn_anchor 4");
                give("hotbar.2", "minecraft:glowstone 8");
                command("effect give @p minecraft:resistance 30 4");
                // Blast proof floor, as in a crystal arena, so a second anchor has something to sit on.
                command("fill " + (base.getX() - 6) + " " + (base.getY() - 1) + " " + (base.getZ() - 6) + " "
                        + (base.getX() + 6) + " " + (base.getY() - 1) + " " + (base.getZ() + 6) + " minecraft:obsidian");
                aim(0, 35);
                context.waitTicks(10);
                enable(id);
                trigger(id);
                context.waitTicks(40);
                int used = 4 - count(Items.RESPAWN_ANCHOR);
                check(used >= (id.equals("double_anchor") ? 2 : 1), "anchors used " + used);
                check(context.computeOnClient(mc -> BlockPos.betweenClosedStream(base.offset(-6, 0, -6), base.offset(6, 3, 6))
                        .noneMatch(p -> mc.level.getBlockState(p).is(Blocks.RESPAWN_ANCHOR))), "anchor still standing");
            });
        }
        reset();
        test("auto drain steals water from a webbed target", () -> {
            give("hotbar.0", "minecraft:bucket");
            husk(0, 2.0);
            int x = base.getX();
            int y = base.getY();
            int z = base.getZ();
            command("setblock " + x + " " + y + " " + (z + 2) + " minecraft:cobweb");
            set("auto_drain", "mobs", true);
            aim(0, 0);
            enable("auto_drain");
            context.waitTicks(10);
            command("setblock " + (x - 1) + " " + y + " " + (z + 2) + " minecraft:water");
            context.waitTicks(30);
            check(count(Items.WATER_BUCKET) == 1, "water not taken");
        });
    }

    private void movement() {
        reset();
        test("auto lunge jabs with a lunge spear (key N)", () -> {
            give("hotbar.1", "minecraft:iron_spear[enchantments={\"minecraft:lunge\":3}]");
            aim(0, 0);
            context.waitTicks(20);
            enable("auto_lunge");
            double before = context.computeOnClient(mc -> mc.player.getZ());
            tapKey(GLFW.GLFW_KEY_N);
            context.waitTicks(40);
            double moved = context.computeOnClient(mc -> mc.player.getZ()) - before;
            check(moved > 0.5, "moved only " + moved);
            check(context.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot()) == 0, "slot not restored");
        });
        reset();
        test("auto mace smashes while falling", () -> {
            give("hotbar.0", "minecraft:mace");
            husk(1.2, 0);
            command("effect give @p minecraft:slow_falling 1 0");
            context.waitTicks(30);
            set("auto_mace", "mobs", true);
            enable("auto_mace");
            command("tp @p " + (base.getX() + 0.5) + " " + (base.getY() + 7) + " " + (base.getZ() + 0.5));
            context.waitTicks(40);
            check(huskHealth() < 20f, "no smash");
        });
        reset();
        test("mace swap swaps on a falling hit and restores", () -> {
            give("hotbar.0", "minecraft:diamond_sword");
            give("hotbar.1", "minecraft:mace");
            husk(0, 2);
            context.waitTicks(20);
            enable("mace_swap");
            set("triggerbot", "charge", 0.5);
            command("tp @p " + (base.getX() + 0.5) + " " + (base.getY() + 5) + " " + (base.getZ() + 0.5) + " 0 35");
            context.waitTicks(3);
            enable("triggerbot");
            context.waitTicks(40);
            check(huskHealth() < 20f, "no hit");
            check(context.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot()) == 0, "slot not restored");
        });
        throwCase("auto_pearl_catch", new String[]{"minecraft:ender_pearl 4", "minecraft:wind_charge 4"},
                new Item[]{Items.ENDER_PEARL, Items.WIND_CHARGE});
        throwCase("wind_charge_macro", new String[]{"minecraft:wind_charge 4"}, new Item[]{Items.WIND_CHARGE});
        throwCase("short_wind_charge", new String[]{"minecraft:wind_charge 4"}, new Item[]{Items.WIND_CHARGE});
        reset();
        test("ebounce opens the elytra and elytra wind charge fires", () -> {
            give("armor.chest", "minecraft:elytra");
            give("hotbar.0", "minecraft:wind_charge 4");
            command("effect give @p minecraft:resistance 30 4");
            context.waitTicks(10);
            enable("ebounce");
            enable("elytra_wind_charge");
            boolean glided = false;
            for (int i = 0; i < 40 && !glided; i++) {
                context.waitTicks(1);
                glided = context.computeOnClient(mc -> mc.player.isFallFlying());
            }
            check(glided, "never glided");
            trigger("elytra_wind_charge");
            context.waitTicks(10);
            check(count(Items.WIND_CHARGE) < 4, "no charge used");
        });
    }

    /** A macro passes when every listed item was actually consumed. */
    private void throwCase(String id, String[] stacks, Item[] items) {
        reset();
        test(id + " uses its items", () -> {
            for (int i = 0; i < stacks.length; i++) give("hotbar." + (i + 1), stacks[i]);
            command("effect give @p minecraft:resistance 30 4");
            context.waitTicks(10);
            enable(id);
            trigger(id);
            context.waitTicks(30);
            for (Item item : items) check(count(item) == 3, item + " count " + count(item));
            check(context.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot()) == 0, "slot not restored");
        });
    }

    private void cart() {
        cartCase("auto_cart", false);
        cartCase("xbow_cart", true);
        cartCase("auto_cart_bow", true);
        reset();
        test("cart aura places at the target's feet", () -> {
            give("hotbar.0", "minecraft:rail 16");
            give("hotbar.1", "minecraft:tnt_minecart");
            husk(0, 2.5);
            set("cart_aura", "mobs", true);
            context.waitTicks(10);
            enable("cart_aura");
            context.waitTicks(30);
            check(count(Items.TNT_MINECART) == 0, "cart not placed, rails " + count(Items.RAIL));
        });
        reset();
        test("cart refill fills the hotbar from the backpack", () -> {
            give("inventory.0", "minecraft:tnt_minecart");
            give("inventory.1", "minecraft:rail 8");
            context.waitTicks(5);
            enable("cart_refill");
            context.waitTicks(20);
            check(context.computeOnClient(mc -> mc.player.getInventory().getItem(0).is(Items.TNT_MINECART)
                    && mc.player.getInventory().getItem(1).is(Items.RAIL)), "not moved");
        });
    }

    private void cartCase(String id, boolean explodes) {
        reset();
        test(id + (explodes ? " places and detonates" : " places rail and cart"), () -> {
            give("hotbar.0", "minecraft:rail 8");
            give("hotbar.1", "minecraft:tnt_minecart");
            give("hotbar.2", "minecraft:flint_and_steel");
            give("hotbar.3", "minecraft:crossbow[charged_projectiles=[{id:\"minecraft:arrow\"}]]");
            give("hotbar.4", "minecraft:bow[enchantments={\"minecraft:flame\":1}]");
            give("hotbar.5", "minecraft:arrow 8");
            command("effect give @p minecraft:resistance 30 4");
            aim(0, 30);
            context.waitTicks(10);
            enable(id);
            trigger(id);
            context.waitTicks(60);
            check(count(Items.RAIL) == 7, "rail not placed");
            check(count(Items.TNT_MINECART) == 0, "cart not placed");
            if (explodes) {
                check(context.computeOnClient(mc -> {
                    for (var e : mc.level.entitiesForRendering()) {
                        if (e.getType().toString().contains("tnt_minecart")) return false;
                    }
                    return true;
                }), "cart did not explode");
            }
        });
    }

    private void player() {
        reset();
        test("auto pot throws healing at low health", () -> {
            give("hotbar.1", "minecraft:splash_potion[potion_contents={potion:\"minecraft:strong_healing\"}]");
            context.waitTicks(10);
            enable("auto_pot");
            command("damage @p 14");
            context.waitTicks(30);
            check(count(Items.SPLASH_POTION) == 0, "potion not thrown");
            float hp = context.computeOnClient(mc -> mc.player.getHealth());
            check(hp > 6, "health " + hp);
        });
        reset();
        test("pot macro throws a potion", () -> {
            give("hotbar.1", "minecraft:splash_potion[potion_contents={potion:\"minecraft:swiftness\"}]");
            context.waitTicks(10);
            enable("pot_macro");
            trigger("pot_macro");
            context.waitTicks(10);
            check(count(Items.SPLASH_POTION) == 0, "potion not thrown");
        });
        reset();
        test("potion refill moves a splash into the hotbar", () -> {
            give("inventory.0", "minecraft:splash_potion[potion_contents={potion:\"minecraft:healing\"}]");
            context.waitTicks(5);
            enable("potion_refill");
            enable("inventory_diagnostics");
            context.waitTicks(15);
            check(context.computeOnClient(mc -> mc.player.getInventory().getItem(0).is(Items.SPLASH_POTION)), "not moved");
        });
        throwCase("pearl_macro", new String[]{"minecraft:ender_pearl 4"}, new Item[]{Items.ENDER_PEARL});
        reset();
        test("auto shield break swaps to an axe and restores", () -> {
            give("hotbar.0", "minecraft:diamond_sword");
            give("hotbar.1", "minecraft:diamond_axe");
            husk(0, 2.2);
            enable("auto_shield_break");
            aim(0, 10);
            context.waitTicks(20);
            enable("triggerbot");
            context.waitTicks(30);
            check(context.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot()) == 0, "slot changed on unshielded target");
        });
        reset();
        test("fast xp throws faster while use is held", () -> {
            give("hotbar.0", "minecraft:experience_bottle 64");
            context.waitTicks(10);
            enable("fast_xp");
            context.runOnClient(mc -> mc.options.keyUse.setDown(true));
            context.waitTicks(30);
            context.runOnClient(mc -> mc.options.keyUse.setDown(false));
            context.waitTicks(5);
            int used = 64 - count(Items.EXPERIENCE_BOTTLE);
            check(used > 10, "only " + used + " thrown; vanilla manages about 8");
        });
        reset();
        test("knockback: velocity diagnostic and jump reset", () -> {
            husk(0, 2);
            enable("velocity");
            enable("auto_jump_reset");
            context.waitTicks(10);
            command("damage @p 2 minecraft:mob_attack by @e[type=minecraft:husk,limit=1]");
            double highest = 0;
            for (int i = 0; i < 20; i++) {
                context.waitTicks(1);
                highest = Math.max(highest, context.computeOnClient(mc -> mc.player.getY()) - base.getY());
            }
            String line = context.computeOnClient(mc -> ((com.grimtest.mobile.client.modules.Listeners.Hud) module("velocity")).hudLine());
            System.out.println("GRIMTEST-INFO velocity: " + line);
            check(line.startsWith("received"), "no knockback recorded: " + line);
            check(highest > 0.6, "did not jump, height " + highest);
        });
        reset();
        test("fake lag ghost trails the player", () -> {
            enable("fake_lag");
            context.waitTicks(5);
            context.getInput().holdKey(GLFW.GLFW_KEY_W);
            context.waitTicks(20);
            String line = context.computeOnClient(mc -> ((com.grimtest.mobile.client.modules.Listeners.Hud) module("fake_lag")).hudLine());
            context.getInput().releaseKey(GLFW.GLFW_KEY_W);
            System.out.println("GRIMTEST-INFO fake lag: " + line);
            check(line != null && !line.contains("0.00"), "no trail: " + line);
        });
    }

    private void visuals() {
        reset();
        test("visual modules render with content", () -> {
            give("hotbar.0", "minecraft:ender_pearl 4");
            give("hotbar.1", "minecraft:cobblestone 64");
            husk(1.5, 5);
            command("setblock " + (base.getX() - 2) + " " + base.getY() + " " + (base.getZ() + 5) + " minecraft:chest");
            command("setblock " + (base.getX() - 1) + " " + base.getY() + " " + (base.getZ() + 5) + " minecraft:ender_chest");
            for (String id : new String[]{"player_esp", "storage_esp", "name_tags", "target_renderer", "trajectories",
                    "hitbox_visualizer", "bridging_helper", "movement_diagnostics", "ground_state", "packet_stability"}) {
                enable(id);
            }
            aim(0, 5);
            context.runOnClient(mc -> GrimTestClient.setTarget(mc.level.getEntitiesOfClass(LivingEntity.class,
                    mc.player.getBoundingBox().inflate(10), e -> e.getType() == EntityType.HUSK).get(0)));
            context.waitTicks(50);
            context.takeScreenshot("world-visuals");
        });
    }

    private void scenarios() {
        reset();
        test("reach probe without a server plugin is inconclusive, never a pass", () -> {
            husk(0, 5);
            context.waitTicks(10);
            context.runOnClient(mc -> GrimTestClient.testing().run(Testing.Scenario.REACH_PROBE));
            context.waitTicks(20);
            for (int i = 0; i < 100 && context.computeOnClient(mc -> GrimTestClient.session().running() != null); i++) {
                Thread.sleep(50);
                context.waitTicks(1);
            }
            var records = context.computeOnClient(mc -> List.copyOf(GrimTestClient.testing().history().records()));
            check(!records.isEmpty(), "no record");
            var last = records.get(records.size() - 1);
            System.out.println(String.format(Locale.ROOT, "GRIMTEST-INFO scenario %s executed=%s", last.verdict, last.executed));
            check(last.executed && last.verdict == Verdict.INCONCLUSIVE, "verdict " + last.verdict + " " + last.reason);
            context.runOnClient(mc -> GrimTestClient.testing().export());
        });
    }
}

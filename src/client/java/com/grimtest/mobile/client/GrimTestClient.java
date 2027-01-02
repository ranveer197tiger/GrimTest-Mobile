package com.grimtest.mobile.client;

import com.grimtest.mobile.client.gui.ClickGui;
import com.grimtest.mobile.client.modules.Listeners;
import com.grimtest.mobile.client.modules.Modules;
import com.grimtest.mobile.client.net.BridgePayload;
import com.grimtest.mobile.client.util.Game;
import com.grimtest.mobile.client.util.MacroRunner;
import com.grimtest.mobile.core.ConfigManager;
import com.grimtest.mobile.core.Module;
import com.grimtest.mobile.core.ModuleRegistry;
import com.grimtest.mobile.core.math.PacketStats;
import com.grimtest.mobile.core.testing.TestHistory;
import com.grimtest.mobile.core.testing.TestSession;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

public final class GrimTestClient implements ClientModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("grimtest");

    private static ModuleRegistry registry;
    private static ConfigManager config;
    private static TestSession session;
    private static Testing testing;
    private static Access access;
    private static final MacroRunner MACROS = new MacroRunner();
    private static final PacketStats PACKETS = new PacketStats();
    private static Entity target;
    private static long targetAt;

    private final Set<Module> heldKeys = new HashSet<>();
    private KeyMapping guiKey;
    private boolean openGui;

    @Override
    public void onInitializeClient() {
        Path dir = FabricLoader.getInstance().getConfigDir().resolve("grimtest");
        session = new TestSession();
        TestHistory history = new TestHistory(dir);
        history.load();
        testing = new Testing(session, history);
        access = new Access(dir);
        registry = new ModuleRegistry(() -> access.allowed());
        registry.onError((m, t) -> LOG.error("Module {} failed", m.id, t));
        Modules.registerAll(registry);
        config = new ConfigManager(dir, registry);
        config.load();

        PayloadTypeRegistry.playC2S().register(BridgePayload.TYPE, BridgePayload.CODEC);
        PayloadTypeRegistry.playS2C().register(BridgePayload.TYPE, BridgePayload.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(BridgePayload.TYPE,
                (payload, context) -> context.client().execute(() -> testing.receive(payload.json())));

        guiKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.grimtest.gui", InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_RIGHT_SHIFT, KeyMapping.Category.register(Identifier.fromNamespaceAndPath("grimtest", "main"))));

        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> config.save());
        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> testing.reset());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
            MACROS.finish();
            testing.reset();
            config.save();
        });
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide() && player == Minecraft.getInstance().player) testing.countAttack();
            return InteractionResult.PASS;
        });
        WorldRenderEvents.END_EXTRACTION.register(context -> renderWorld());
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("grimtest", "hud"), (g, delta) -> renderHud(g));
        ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
            if (screen instanceof PauseScreen) {
                Screens.getButtons(screen).add(Button.builder(Component.literal("GrimTest"),
                        b -> mc.setScreen(new ClickGui())).bounds(4, 4, 72, 20).build());
            }
        });
        registerCommands();
        LOG.info("GrimTest Mobile loaded with {} modules", registry.all().size());
    }

    private void registerCommands() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(
                ClientCommandManager.literal("grimtest")
                        .executes(c -> {
                            openGui = true;
                            return 1;
                        })
                        .then(ClientCommandManager.literal("export").executes(c -> {
                            testing.export();
                            return 1;
                        }))
                        .then(ClientCommandManager.literal("run")
                                .then(ClientCommandManager.argument("module", StringArgumentType.word()).executes(c -> {
                                    Module m = registry.get(StringArgumentType.getString(c, "module"));
                                    if (m == null) Game.message("No such module");
                                    else Minecraft.getInstance().execute(() -> activate(m));
                                    return 1;
                                })))
                        .then(ClientCommandManager.literal("profile")
                                .then(ClientCommandManager.argument("name", StringArgumentType.word()).executes(c -> {
                                    String name = StringArgumentType.getString(c, "name");
                                    boolean ok = config.switchTo(name) || config.create(name);
                                    Game.message(ok ? "Profile: " + config.profile() : "Invalid profile name");
                                    return 1;
                                })))));
    }

    /** What a module's keybind does: fire a macro, or toggle. */
    public static void activate(Module m) {
        if (!m.isMacro()) {
            m.setEnabled(!m.isEnabled());
            Game.message(m.name + (m.isEnabled() ? " on" : " off"));
        } else if (registry.active(m)) {
            registry.run(m, m::onTrigger);
        } else {
            Game.message(m.isEnabled() ? m.name + " is locked on this server" : "Enable " + m.name + " first");
        }
    }

    private void tick(Minecraft mc) {
        access.update();
        while (guiKey.consumeClick()) openGui = true;
        if (openGui && mc.screen == null) mc.setScreen(new ClickGui());
        openGui = false;
        for (Module m : registry.all()) {
            boolean down = m.key() != Module.NO_KEY && InputConstants.isKeyDown(mc.getWindow(), m.key());
            if (!down) heldKeys.remove(m);
            else if (heldKeys.add(m) && mc.screen == null && mc.player != null) activate(m);
        }
        long now = System.currentTimeMillis();
        MACROS.tick();
        if (Game.ready()) registry.tick();
        testing.tick(now);
        config.tick(now);
        if (target != null && (now - targetAt > 3000 || !target.isAlive())) target = null;
    }

    private void renderWorld() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        try (var ignored = mc.levelRenderer.collectPerFrameGizmos()) {
            registry.dispatch(Listeners.Render.class, r -> r.onRender(partial));
        }
    }

    private void renderHud(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.screen instanceof ClickGui) return;
        int y = 4;
        boolean locked = false;
        int limit = mc.getWindow().getGuiScaledHeight() / 2;
        int hidden = 0;
        for (Module m : registry.all()) {
            if (!m.isEnabled()) continue;
            if (!registry.active(m)) {
                locked = true;
                continue;
            }
            if (y >= limit) {
                hidden++;
                continue;
            }
            String line = m instanceof Listeners.Hud hud ? hud.hudLine() : null;
            g.drawString(mc.font, line == null ? m.name : m.name + ": " + line, 4, y, 0xFFC9A6FF);
            y += 10;
        }
        if (hidden > 0) {
            g.drawString(mc.font, "+" + hidden + " more", 4, y, 0xFF9D8FBA);
            y += 10;
        }
        if (locked) {
            g.drawString(mc.font, "Some modules are locked here (see menu)", 4, y, 0xFFFF7777);
            y += 10;
        }
        if (session.running() != null) {
            g.drawString(mc.font, testing.status(), 4, y, 0xFFFFDD55);
            y += 10;
        }
        String flag = testing.recentViolation();
        if (flag != null && registry.get("violation_alerts").isEnabled()) {
            g.drawCenteredString(mc.font, flag, mc.getWindow().getGuiScaledWidth() / 2, 24, 0xFFFF5555);
        }
    }

    public static ModuleRegistry registry() {
        return registry;
    }

    public static ConfigManager config() {
        return config;
    }

    public static Testing testing() {
        return testing;
    }

    public static TestSession session() {
        return session;
    }

    public static Access access() {
        return access;
    }

    public static MacroRunner macros() {
        return MACROS;
    }

    public static PacketStats packets() {
        return PACKETS;
    }

    public static Entity target() {
        return target;
    }

    public static void setTarget(Entity e) {
        target = e;
        targetAt = System.currentTimeMillis();
    }
}

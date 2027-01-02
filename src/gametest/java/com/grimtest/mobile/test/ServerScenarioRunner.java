package com.grimtest.mobile.test;

import com.grimtest.mobile.client.GrimTestClient;
import com.grimtest.mobile.client.Testing;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Only active with -Dgrimtest.server. Joins a real Paper + GrimAC server and runs the scenarios in
 * real time, so timing based checks see an ordinary client.
 */
public final class ServerScenarioRunner implements ClientModInitializer {
    private final Minecraft mc = Minecraft.getInstance();

    @Override
    public void onInitializeClient() {
        String address = System.getProperty("grimtest.server");
        if (address == null) return;
        Thread thread = new Thread(() -> {
            try {
                run(address);
            } catch (Throwable t) {
                System.out.println("GRIMTEST-SERVER ERROR " + t);
            } finally {
                mc.execute(mc::stop);
            }
        }, "grimtest-server-test");
        thread.setDaemon(true);
        thread.start();
    }

    private <T> T on(Supplier<T> action) {
        return mc.submit(action).join();
    }

    private void act(Runnable action) {
        mc.submit(action).join();
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean await(BooleanSupplier condition, int seconds) {
        for (int i = 0; i < seconds * 10; i++) {
            if (condition.getAsBoolean()) return true;
            sleep(100);
        }
        return false;
    }

    private void console(String command) throws IOException {
        Files.writeString(Path.of(System.getProperty("grimtest.console")), command + "\n", StandardOpenOption.APPEND);
        sleep(300);
    }

    private void run(String address) throws IOException {
        sleep(5000);
        if (!await(() -> on(() -> mc.getOverlay() == null && mc.screen != null), 120)) throw new IllegalStateException("no menu");
        act(() -> ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address),
                new ServerData("GrimTest", address, ServerData.Type.OTHER), false, null));
        if (!await(() -> on(() -> mc.player != null && mc.level != null), 60)) throw new IllegalStateException("could not join");
        act(() -> mc.setScreen(null));
        console("fill -8 -61 -8 8 -61 60 minecraft:stone");
        boolean bridged = await(() -> on(() -> GrimTestClient.session().bridge()), 15);
        System.out.println("GRIMTEST-SERVER bridge=" + bridged + " grim=" + on(() -> GrimTestClient.session().grim())
                + " authorized=" + on(() -> GrimTestClient.session().authorized()));
        sleep(8000);

        scenario(Testing.Scenario.REACH_PROBE, 5.0);
        scenario(Testing.Scenario.REACH_LEGIT, 2.8);
        scenario(Testing.Scenario.GROUND_PROBE, -1);
        scenario(Testing.Scenario.WALK, -1);
        scenario(Testing.Scenario.OBSERVE, -1);
        act(() -> GrimTestClient.testing().export());
        sleep(1000);
        act(() -> mc.disconnectFromWorld(net.minecraft.network.chat.Component.literal("done")));
        sleep(2000);
    }

    private void scenario(Testing.Scenario scenario, double targetDistance) throws IOException {
        console("kill @e[type=minecraft:husk]");
        console("tp GrimTester 0.5 -60 0.5 0 0");
        if (targetDistance > 0) {
            console("summon minecraft:husk 0.5 -60 " + (0.5 + targetDistance) + " {NoAI:1b,PersistenceRequired:1b,Silent:1b}");
        }
        // Let the teleport settle and GrimAC's setback state clear.
        sleep(4000);
        int before = on(() -> GrimTestClient.testing().history().records().size());
        act(() -> GrimTestClient.testing().run(scenario));
        if (scenario == Testing.Scenario.WALK) act(() -> mc.options.keyUp.setDown(true));
        boolean finished = await(() -> on(() -> GrimTestClient.testing().history().records().size()) > before, 45);
        act(() -> mc.options.keyUp.setDown(false));
        if (!finished) {
            System.out.println("GRIMTEST-SERVER " + scenario + " did not finish: " + on(() -> GrimTestClient.testing().status()));
            return;
        }
        var record = on(() -> GrimTestClient.testing().history().records().get(GrimTestClient.testing().history().records().size() - 1));
        System.out.println("GRIMTEST-SERVER " + scenario + " verdict=" + record.verdict + " executed=" + record.executed
                + " confirmed=" + record.serverConfirmed + " flags=" + record.violations.stream().map(v -> v.check()).distinct().toList()
                + " observations=" + record.observations + " :: " + record.reason);
    }
}

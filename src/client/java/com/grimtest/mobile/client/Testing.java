package com.grimtest.mobile.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.grimtest.mobile.client.net.BridgePayload;
import com.grimtest.mobile.client.util.Game;
import com.grimtest.mobile.client.util.Macro;
import com.grimtest.mobile.core.testing.Expectation;
import com.grimtest.mobile.core.testing.TestHistory;
import com.grimtest.mobile.core.testing.TestRecord;
import com.grimtest.mobile.core.testing.TestSession;
import com.grimtest.mobile.core.testing.Violation;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Path;

/** GrimAC test scenarios and the conversation with the server plugin. */
public final class Testing {
    public enum Scenario {
        REACH_PROBE("Reach probe (expect flag)", Expectation.EXPECT_VIOLATION, 3000),
        REACH_LEGIT("Legit hit (expect clean)", Expectation.EXPECT_CLEAN, 3000),
        GROUND_PROBE("Ground spoof probe (expect flag)", Expectation.EXPECT_VIOLATION, 4000),
        WALK("Walk 10s (expect clean)", Expectation.EXPECT_CLEAN, 10000),
        OBSERVE("Observe combat 30s", Expectation.OBSERVE_ONLY, 30000);

        public final String title;
        final Expectation expectation;
        final long windowMs;

        Scenario(String title, Expectation expectation, long windowMs) {
            this.title = title;
            this.expectation = expectation;
            this.windowMs = windowMs;
        }
    }

    private final TestSession session;
    private final TestHistory history;
    private String status = "";
    private boolean helloSent;
    private boolean ending;
    private long endingAt;
    private Vec3 startPos;
    private Vec3 lastPos;
    private double walked;
    private int attacks;
    private String lastViolation = "";
    private long lastViolationAt;

    Testing(TestSession session, TestHistory history) {
        this.session = session;
        this.history = history;
    }

    public String status() {
        TestRecord r = session.running();
        return r != null ? "Running: " + r.scenario : status;
    }

    public TestHistory history() {
        return history;
    }

    public String recentViolation() {
        return System.currentTimeMillis() - lastViolationAt < 6000 ? lastViolation : null;
    }

    void reset() {
        session.reset();
        helloSent = false;
        ending = false;
        status = "";
    }

    void countAttack() {
        attacks++;
    }

    private void send(String type, String id) {
        if (!ClientPlayNetworking.canSend(BridgePayload.TYPE)) return;
        JsonObject o = new JsonObject();
        o.addProperty("type", type);
        o.addProperty("v", 1);
        if (id != null) o.addProperty("id", id);
        ClientPlayNetworking.send(new BridgePayload(o.toString()));
    }

    void receive(String json) {
        try {
            JsonObject o = JsonParser.parseString(json).getAsJsonObject();
            switch (o.get("type").getAsString()) {
                case "welcome" -> session.welcome(o.get("authorized").getAsBoolean(), o.get("grim").getAsBoolean(),
                        o.get("hook").getAsBoolean(), o.get("exempt").getAsBoolean());
                case "violation" -> {
                    Violation v = new Violation(o.get("check").getAsString(), o.get("vl").getAsDouble(),
                            o.get("verbose").getAsString(), System.currentTimeMillis());
                    session.violation(v);
                    lastViolation = "GrimAC flag: " + v.check() + " vl " + v.level();
                    lastViolationAt = v.time();
                }
                case "observed" -> {
                    TestRecord r = session.running();
                    if (r == null) return;
                    // Movement tests need the server to have seen movement; attack tests need a swing.
                    boolean movement = r.scenario.equals(Scenario.WALK.title) || r.scenario.equals(Scenario.GROUND_PROBE.title);
                    r.observations.put("server saw", o.get("swings").getAsInt() + " swings, " + o.get("moves").getAsInt() + " moves");
                    session.observed(o.get("id").getAsString(), o.get(movement ? "moves" : "swings").getAsInt() > 0,
                            o.get("exempt").getAsBoolean());
                }
                default -> GrimTestClient.LOG.warn("Unknown bridge message");
            }
        } catch (RuntimeException e) {
            GrimTestClient.LOG.warn("Ignored malformed bridge message", e);
        }
    }

    public void run(Scenario s) {
        Minecraft mc = Minecraft.getInstance();
        if (!Game.ready() || !GrimTestClient.access().allowed()) {
            status = "Locked: tests need singleplayer or an approved server";
            return;
        }
        if (session.running() != null || GrimTestClient.macros().busy()) {
            status = "Something is already running";
            return;
        }
        TestRecord r = session.begin(s.title, s.expectation, System.currentTimeMillis(), s.windowMs);
        ending = false;
        attacks = 0;
        walked = 0;
        startPos = lastPos = mc.player.position();
        send("test_begin", r.id);
        Macro macro = new Macro();
        switch (s) {
            case REACH_PROBE -> macro.then(5, () -> attackAt(r, 3.4, 5.5));
            case REACH_LEGIT -> macro.then(5, () -> attackAt(r, 0, 2.8));
            case GROUND_PROBE -> macro.then(5, () -> {
                mc.player.jumpFromGround();
                return true;
            }).then(4, () -> {
                if (mc.player.onGround()) return false;
                mc.player.connection.send(new ServerboundMovePlayerPacket.StatusOnly(true, mc.player.horizontalCollision));
                r.executed = true;
                r.observations.put("sent", "one onGround=true packet while airborne");
                return true;
            });
            case WALK, OBSERVE -> status = s == Scenario.WALK ? "Walk around now" : "Fight your test target now";
        }
        if (s != Scenario.WALK && s != Scenario.OBSERVE) GrimTestClient.macros().start(null, macro);
    }

    private boolean attackAt(TestRecord r, double min, double max) {
        LivingEntity best = null;
        for (LivingEntity e : Game.targets(8, true, true)) {
            double d = Game.reachTo(e);
            if (d >= min && d <= max && (best == null || d < Game.reachTo(best))) best = e;
        }
        if (best == null) {
            r.observations.put("skipped", "no target " + min + "-" + max + " blocks away");
            return false;
        }
        Game.look(best.getBoundingBox().getCenter());
        r.observations.put("distance", String.format(java.util.Locale.ROOT, "%.2f", Game.reachTo(best)));
        Game.attack(best);
        r.executed = true;
        return true;
    }

    void tick(long now) {
        if (!helloSent && ClientPlayNetworking.canSend(BridgePayload.TYPE)) {
            helloSent = true;
            send("hello", null);
        }
        TestRecord r = session.running();
        if (r == null || !Game.ready()) return;
        Vec3 pos = Minecraft.getInstance().player.position();
        walked += Math.min(pos.distanceTo(lastPos), 2);
        lastPos = pos;
        if (!ending && session.windowOver(now)) {
            ending = true;
            endingAt = now;
            if (r.scenario.equals(Scenario.WALK.title)) {
                r.executed = walked >= 3;
                r.observations.put("blocks walked", Integer.toString((int) walked));
            }
            if (r.scenario.equals(Scenario.OBSERVE.title)) {
                r.executed = attacks > 0;
                r.observations.put("attacks", Integer.toString(attacks));
            }
            send("test_end", r.id);
        } else if (ending && now - endingAt > 1000) {
            finish(now);
        }
    }

    private void finish(long now) {
        TestRecord done = session.finish(now);
        if (done == null) return;
        ending = false;
        status = done.verdict + ": " + done.reason;
        Game.message(done.scenario + " -> " + status);
        try {
            history.add(done);
        } catch (IOException e) {
            GrimTestClient.LOG.warn("Could not save test history", e);
        }
    }

    public void export() {
        try {
            Path p = history.export();
            status = "Report saved: config/grimtest/reports/" + p.getFileName();
        } catch (IOException e) {
            status = "Export failed: " + e.getMessage();
        }
        Game.message(status);
    }
}

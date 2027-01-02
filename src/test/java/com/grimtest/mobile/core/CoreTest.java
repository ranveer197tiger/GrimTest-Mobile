package com.grimtest.mobile.core;

import com.grimtest.mobile.core.math.CombatMath;
import com.grimtest.mobile.core.math.PacketStats;
import com.grimtest.mobile.core.testing.Expectation;
import com.grimtest.mobile.core.testing.TestHistory;
import com.grimtest.mobile.core.testing.TestRecord;
import com.grimtest.mobile.core.testing.TestSession;
import com.grimtest.mobile.core.testing.Verdict;
import com.grimtest.mobile.core.testing.Violation;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CoreTest {
    @Rule
    public final TemporaryFolder tmp = new TemporaryFolder();

    private static final class Sample extends Module {
        final Setting.Num range = add(new Setting.Num("range", "Range", 3, 1, 6, 0.5));
        final Setting.Bool players = add(new Setting.Bool("players", "Players", true));
        final Setting.Mode mode = add(new Setting.Mode("mode", "Mode", "A", "B"));
        final Setting.Color color = add(new Setting.Color("color", "Color", 0xFF00FF00));

        Sample(String id, boolean lockedModule) {
            super(id, "Name " + id, Category.COMBAT, "");
            if (lockedModule) testEnvironmentOnly();
        }
    }

    private static final class Broken extends Module {
        Broken() {
            super("broken", "Broken", Category.UTILITY, "");
        }

        @Override
        public void onTick() {
            throw new IllegalStateException("boom");
        }
    }

    @Test(expected = IllegalStateException.class)
    public void duplicateModuleIsRejected() {
        ModuleRegistry r = new ModuleRegistry(() -> true);
        r.register(new Sample("a", false));
        r.register(new Sample("a", false));
    }

    @Test
    public void lockedModuleOnlyActiveWhenAuthorized() {
        boolean[] auth = {false};
        ModuleRegistry r = new ModuleRegistry(() -> auth[0]);
        Sample s = r.register(new Sample("a", true));
        s.setEnabled(true);
        assertFalse(r.active(s));
        auth[0] = true;
        assertTrue(r.active(s));
    }

    @Test
    public void failingModuleIsDisabledNotFatal() {
        ModuleRegistry r = new ModuleRegistry(() -> true);
        Broken b = r.register(new Broken());
        b.setEnabled(true);
        for (int i = 0; i < 5; i++) r.tick();
        assertFalse(b.isEnabled());
        assertTrue(b.lastError().contains("boom"));
    }

    @Test
    public void configRoundTripAndProfiles() {
        Path dir = tmp.getRoot().toPath();
        ModuleRegistry r = new ModuleRegistry(() -> true);
        Sample s = r.register(new Sample("a", false));
        ConfigManager c = new ConfigManager(dir, r);
        c.load();
        s.range.set(4.5);
        s.players.set(false);
        s.mode.set("B");
        s.color.set(0x80123456);
        s.setKey(78);
        s.setEnabled(true);
        assertTrue(c.save());

        ModuleRegistry r2 = new ModuleRegistry(() -> true);
        Sample s2 = r2.register(new Sample("a", false));
        ConfigManager c2 = new ConfigManager(dir, r2);
        c2.load();
        assertEquals(4.5, s2.range.val(), 0);
        assertFalse(s2.players.on());
        assertEquals("B", s2.mode.get());
        assertEquals(0x80123456, s2.color.argb());
        assertEquals(78, s2.key());
        assertTrue(s2.isEnabled());

        assertTrue(c2.create("pvp"));
        s2.range.set(2.0);
        assertTrue(c2.switchTo("default"));
        assertEquals(4.5, s2.range.val(), 0);
        assertTrue(c2.switchTo("pvp"));
        assertEquals(2.0, s2.range.val(), 0);
        assertTrue(c2.delete("pvp"));
        assertEquals("default", c2.profile());
        assertFalse(c2.delete("default"));
    }

    @Test
    public void corruptedConfigFallsBackToDefaults() throws Exception {
        Path dir = tmp.getRoot().toPath();
        Files.createDirectories(dir.resolve("profiles"));
        Files.writeString(dir.resolve("profiles/default.json"), "{ not json");
        ModuleRegistry r = new ModuleRegistry(() -> true);
        Sample s = r.register(new Sample("a", false));
        ConfigManager c = new ConfigManager(dir, r);
        c.load();
        assertEquals(3.0, s.range.val(), 0);
        assertTrue(c.warning().contains("backed up"));
        try (var files = Files.list(dir.resolve("profiles"))) {
            assertTrue(files.anyMatch(p -> p.toString().contains("corrupt")));
        }
    }

    @Test
    public void badValuesAreIgnored() throws Exception {
        Path dir = tmp.getRoot().toPath();
        Files.createDirectories(dir.resolve("profiles"));
        Files.writeString(dir.resolve("profiles/default.json"),
                "{\"modules\":{\"a\":{\"settings\":{\"range\":999,\"mode\":\"Z\",\"players\":\"x\",\"color\":\"red\"}}}}");
        ModuleRegistry r = new ModuleRegistry(() -> true);
        Sample s = r.register(new Sample("a", false));
        new ConfigManager(dir, r).load();
        assertEquals(6.0, s.range.val(), 0);
        assertEquals("A", s.mode.get());
        assertTrue(s.players.on());
        assertEquals(0xFF00FF00, s.color.argb());
    }

    private static TestRecord run(TestSession s, Expectation e, boolean executed, boolean confirmed, boolean flag) {
        TestRecord r = s.begin("t", e, 0, 10);
        r.executed = executed;
        if (flag) s.violation(new Violation("Reach", 1, "", 1));
        s.observed(r.id, confirmed, false);
        return s.finish(20);
    }

    @Test
    public void silenceIsNotAPass() {
        TestSession s = new TestSession();
        assertEquals(Verdict.INCONCLUSIVE, run(s, Expectation.EXPECT_CLEAN, true, true, false).verdict);
        s.welcome(true, true, true, false);
        assertEquals(Verdict.INCONCLUSIVE, run(s, Expectation.EXPECT_CLEAN, true, true, false).verdict);
        assertEquals(Verdict.FAILED, run(s, Expectation.EXPECT_VIOLATION, true, true, false).verdict);
        assertEquals(Verdict.INCONCLUSIVE, run(s, Expectation.EXPECT_VIOLATION, true, false, false).verdict);
        assertEquals(Verdict.PASSED, run(s, Expectation.EXPECT_VIOLATION, true, true, true).verdict);
        assertEquals(Verdict.PASSED, run(s, Expectation.EXPECT_CLEAN, true, true, false).verdict);
        assertEquals(Verdict.FAILED, run(s, Expectation.EXPECT_CLEAN, true, true, true).verdict);
        assertEquals(Verdict.NOT_EXECUTED, run(s, Expectation.EXPECT_CLEAN, false, true, false).verdict);
        assertEquals(Verdict.INCONCLUSIVE, run(s, Expectation.OBSERVE_ONLY, true, true, false).verdict);
    }

    @Test
    public void historyPersistsAndExports() throws Exception {
        Path dir = tmp.getRoot().toPath();
        TestSession s = new TestSession();
        s.welcome(true, true, true, false);
        TestHistory h = new TestHistory(dir);
        h.add(run(s, Expectation.EXPECT_VIOLATION, true, true, true));
        TestHistory again = new TestHistory(dir);
        again.load();
        assertEquals(1, again.records().size());
        String text = Files.readString(again.export());
        assertTrue(text.contains("PASSED: 1"));
        assertTrue(text.contains("flag: Reach"));
    }

    @Test
    public void math() {
        assertEquals(0, CombatMath.smashBonus(1.0), 1e-9);
        assertEquals(12, CombatMath.smashBonus(3), 1e-9);
        assertEquals(22, CombatMath.smashBonus(8), 1e-9);
        assertEquals(24, CombatMath.smashBonus(10), 1e-9);
        assertEquals(85, CombatMath.explosionDamage(0, 1, 6), 1e-9);
        assertEquals(0, CombatMath.explosionDamage(13, 1, 6), 1e-9);
        assertEquals(-90, CombatMath.yawTo(1, 0), 1e-3);
        assertEquals(-175, CombatMath.wrap(185), 1e-3);
        assertEquals(185, CombatMath.approach(175, -175, 30), 1e-3);
        assertEquals(10, CombatMath.afterDefences(10, 0, 0, 0, 0), 1e-9);
        // Full netherite with blast protection takes most of a crystal blast away.
        assertEquals(6.2016, CombatMath.afterDefences(51, 20, 12, 32, 0), 1e-4);
        assertEquals(0, CombatMath.afterDefences(51, 0, 0, 0, 5), 1e-9);
        PacketStats p = new PacketStats();
        p.inbound(1000);
        p.inbound(2800);
        assertEquals(1, p.drain().stalls());
        assertEquals(0, p.drain().inbound());
    }
}

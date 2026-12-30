package com.grimtest.mobile.client.gui;

import com.grimtest.mobile.client.GrimTestClient;
import com.grimtest.mobile.client.Testing;
import com.grimtest.mobile.core.Category;
import com.grimtest.mobile.core.ConfigManager;
import com.grimtest.mobile.core.Module;
import com.grimtest.mobile.core.Setting;
import com.grimtest.mobile.core.testing.TestRecord;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.DoubleConsumer;

/**
 * Touch friendly menu: tap a row to toggle, tap + for settings, drag to scroll, drag sliders.
 */
public final class ClickGui extends Screen {
    private static final int PANEL = 0xF2120B1C;
    private static final int ROW = 0xFF1F1330;
    private static final int ROW_ON = 0xFF2E1A4D;
    private static final int ACCENT = 0xFF8A3FFC;
    private static final int DIM = 0xFF3B2860;
    private static final int TEXT = 0xFFECE4FF;
    private static final int MUTED = 0xFF9D8FBA;
    private static final int RED = 0xFFFF7777;
    private static final String[] CHANNELS = {"Red", "Green", "Blue", "Alpha"};

    private static Category category = Category.COMBAT;
    private static String query = "";
    private static final Set<String> expanded = new HashSet<>();

    /** A tappable or draggable rectangle, rebuilt every frame. */
    private record Hit(String id, int x1, int y1, int x2, int y2, Runnable tap, DoubleConsumer drag) {
        boolean contains(double x, double y) {
            return x >= x1 && x < x2 && y >= y1 && y < y2;
        }
    }

    private final List<Hit> hits = new ArrayList<>();
    private final Map<String, Float> anim = new HashMap<>();
    private List<String> profiles = List.of();
    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;
    private int listTop;
    private int listBottom;
    private double scroll;
    private int maxScroll;
    private Module binding;
    private Hit pressed;
    private Hit dragging;
    private double pressY;
    private boolean scrolling;
    private long lastFrame;
    private float step;
    private boolean clipping;

    public ClickGui() {
        super(Component.literal("GrimTest Mobile"));
    }

    @Override
    protected void init() {
        panelWidth = Math.min(width - 8, 440);
        panelHeight = height - 8;
        left = (width - panelWidth) / 2;
        top = 4;
        listTop = top + 42;
        listBottom = top + panelHeight - 4;
        EditBox search = new EditBox(font, left + 4, top + 22, Math.max(70, panelWidth - 226), 15, Component.literal("Search"));
        search.setHint(Component.literal("Search..."));
        search.setValue(query);
        search.setResponder(s -> {
            query = s;
            scroll = 0;
        });
        addRenderableWidget(search);
        profiles = config().profiles();
        anim.remove("open");
    }

    private static ConfigManager config() {
        return GrimTestClient.config();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        config().save();
        super.onClose();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x70000000);
        g.fill(left, top, left + panelWidth, top + panelHeight, PANEL);
        g.fill(left, top, left + panelWidth, top + 2, ACCENT);
    }

    private float animate(String key, float goal) {
        float now = anim.getOrDefault(key, key.startsWith("k:") ? goal : 0f);
        now += Math.max(-step, Math.min(step, goal - now));
        anim.put(key, now);
        return now;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        long time = System.currentTimeMillis();
        step = lastFrame == 0 ? 0.1f : Math.min(1f, (time - lastFrame) / 140f);
        lastFrame = time;
        hits.clear();
        header(g);
        profileBar(g);
        tabs(g);
        list(g);
        super.render(g, mouseX, mouseY, partialTick);
    }

    private void button(GuiGraphics g, String id, String label, int x, int y, int w, int h, int fill, Runnable tap) {
        g.fill(x, y, x + w, y + h, fill);
        g.drawCenteredString(font, label, x + w / 2, y + (h - 8) / 2, TEXT);
        hit(id, x, y, x + w, y + h, tap, null);
    }

    private void hit(String id, int x1, int y1, int x2, int y2, Runnable tap, DoubleConsumer drag) {
        if (clipping) {
            y1 = Math.max(y1, listTop);
            y2 = Math.min(y2, listBottom);
            if (y2 <= y1) return;
        }
        hits.add(new Hit(id, x1, y1, x2, y2, tap, drag));
    }

    private void header(GuiGraphics g) {
        int right = left + panelWidth - 4;
        g.drawString(font, "GrimTest Mobile", left + 6, top + 8, ACCENT);
        button(g, "close", "X", right - 18, top + 4, 18, 15, DIM, this::onClose);
        String reason = GrimTestClient.access().reason();
        boolean ok = GrimTestClient.access().allowed();
        if (GrimTestClient.access().currentServer() != null) {
            boolean marked = GrimTestClient.access().marked();
            button(g, "server", marked ? "Cheats here: ON" : "Cheats allowed here?", right - 140, top + 4, 118, 15,
                    marked ? ACCENT : DIM, GrimTestClient.access()::toggleMarked);
        } else {
            g.drawString(font, reason, right - 24 - font.width(reason), top + 8, ok ? 0xFF77FF99 : RED);
        }
    }

    private void profileBar(GuiGraphics g) {
        int x = left + panelWidth - 218;
        int y = top + 22;
        button(g, "profile.prev", "<", x, y, 14, 15, DIM, () -> cycle(-1));
        String name = font.plainSubstrByWidth(config().profile(), 56);
        g.drawCenteredString(font, name, x + 44, y + 4, TEXT);
        button(g, "profile.next", ">", x + 74, y, 14, 15, DIM, () -> cycle(1));
        button(g, "profile.new", "New", x + 90, y, 28, 15, DIM, () -> {
            for (int i = 2; i < 100 && !config().create("profile" + i); i++) {
                profiles = config().profiles();
            }
            profiles = config().profiles();
        });
        button(g, "profile.save", "Save", x + 120, y, 30, 15, ACCENT, () -> {
            config().save();
            profiles = config().profiles();
        });
        button(g, "profile.load", "Load", x + 152, y, 30, 15, DIM, () -> config().reload());
        button(g, "profile.delete", "Del", x + 184, y, 30, 15, DIM, () -> {
            config().delete(config().profile());
            profiles = config().profiles();
        });
    }

    private void cycle(int direction) {
        if (profiles.size() < 2) return;
        int i = Math.floorMod(profiles.indexOf(config().profile()) + direction, profiles.size());
        config().switchTo(profiles.get(i));
    }

    private void tabs(GuiGraphics g) {
        Category[] all = Category.values();
        int h = Math.min(20, (listBottom - listTop) / all.length);
        for (int i = 0; i < all.length; i++) {
            Category c = all[i];
            boolean selected = query.isEmpty() && c == category;
            button(g, "tab." + c.name(), c.title, left + 4, listTop + i * h, 66, h - 1, selected ? ACCENT : ROW, () -> {
                category = c;
                scroll = 0;
                anim.remove("open");
                if (!query.isEmpty()) {
                    query = "";
                    rebuildWidgets();
                }
            });
        }
    }

    private void list(GuiGraphics g) {
        int x = left + 74;
        int right = left + panelWidth - 4;
        float open = animate("open", 1);
        x += Math.round((1 - open) * 30);
        g.enableScissor(left + 72, listTop, right, listBottom);
        clipping = true;
        int y = listTop - (int) scroll;
        int startY = y;
        if (query.isEmpty() && category == Category.GRIMTEST) y = testPanel(g, x, right, y);
        for (Module m : GrimTestClient.registry().view(category, query)) y = module(g, m, x, right, y);
        clipping = false;
        g.disableScissor();
        maxScroll = Math.max(0, y - startY - (listBottom - listTop));
        scroll = Math.max(0, Math.min(maxScroll, scroll));
        if (maxScroll > 0) {
            int view = listBottom - listTop;
            int bar = Math.max(12, view * view / (view + maxScroll));
            int at = listTop + (int) ((view - bar) * scroll / maxScroll);
            g.fill(right, at, right + 2, at + bar, ACCENT);
        }
    }

    private int module(GuiGraphics g, Module m, int x, int right, int y) {
        boolean open = expanded.contains(m.id);
        boolean locked = m.requiresTestEnvironment() && !GrimTestClient.access().allowed();
        g.fill(x, y, right, y + 19, m.isEnabled() ? ROW_ON : ROW);
        float on = animate("k:" + m.id, m.isEnabled() ? 1 : 0);
        g.fill(x + 4, y + 5, x + 24, y + 14, m.isEnabled() ? ACCENT : DIM);
        int knob = x + 5 + Math.round(on * 11);
        g.fill(knob, y + 4, knob + 7, y + 15, TEXT);
        g.drawString(font, m.name, x + 30, y + 6, locked ? MUTED : TEXT);
        String tag = m.lastError() != null ? "ERROR" : locked ? "locked"
                : m.status() != Module.Status.FULL ? m.status().title : m.isMacro() ? keyName(m.key()) : "";
        int tagRight = right - (m.isMacro() ? 58 : 24);
        if (font.width(tag) < tagRight - (x + 34) - font.width(m.name)) {
            g.drawString(font, tag, tagRight - font.width(tag), y + 6, m.lastError() != null ? RED : MUTED);
        }
        hit("toggle." + m.id, x, y, right - 20, y + 19, () -> m.setEnabled(!m.isEnabled()), null);
        if (m.isMacro()) {
            button(g, "run." + m.id, "Run", right - 54, y + 2, 30, 15, DIM, () -> {
                super.onClose();
                GrimTestClient.activate(m);
            });
        }
        button(g, "expand." + m.id, open ? "-" : "+", right - 20, y, 20, 19, DIM, () -> {
            if (!expanded.remove(m.id)) expanded.add(m.id);
        });
        y += 20;
        float reveal = animate("x:" + m.id, open ? 1 : 0);
        if (reveal <= 0) return y;
        return details(g, m, x + 8, right, y, reveal);
    }

    private int details(GuiGraphics g, Module m, int x, int right, int y, float reveal) {
        int start = y;
        String description = m.lastError() != null ? m.lastError() : m.description;
        for (var line : font.split(Component.literal(description), right - x - 4)) {
            g.drawString(font, line, x, y + 2, m.lastError() != null ? RED : MUTED);
            y += 10;
        }
        y += 4;
        int bar = x + (right - x) / 2;
        for (Setting<?> s : m.settings()) {
            String id = m.id + "." + s.id;
            g.drawString(font, s.label, x, y + 3, TEXT);
            if (s instanceof Setting.Bool b) {
                button(g, id, b.display(), bar, y, right - bar, 13, b.on() ? ACCENT : DIM, b::toggle);
            } else if (s instanceof Setting.Mode mode) {
                button(g, id, mode.display(), bar, y, right - bar, 13, DIM, mode::next);
            } else if (s instanceof Setting.Num n) {
                slider(g, id, n.display(), bar, right, y, n.fraction(), n::setFraction);
            } else if (s instanceof Setting.Color c) {
                g.fill(bar, y, right, y + 13, c.argb());
                for (int channel = 0; channel < 4; channel++) {
                    y += 15;
                    int ch = channel;
                    g.drawString(font, "  " + CHANNELS[ch], x, y + 3, MUTED);
                    slider(g, id + "." + ch, Integer.toString(c.channel(ch)), bar, right, y, c.channel(ch) / 255.0,
                            f -> c.setChannel(ch, (int) Math.round(f * 255)));
                }
            }
            y += 15;
        }
        g.drawString(font, "Keybind", x, y + 3, TEXT);
        button(g, m.id + ".key", binding == m ? "press a key..." : keyName(m.key()), bar, y, right - bar - 42, 13,
                binding == m ? ACCENT : DIM, () -> binding = m);
        button(g, m.id + ".unbind", "Clear", right - 40, y, 40, 13, DIM, () -> m.setKey(Module.NO_KEY));
        y += 17;
        return start + Math.round((y - start) * reveal);
    }

    private void slider(GuiGraphics g, String id, String label, int x1, int x2, int y, double fraction, DoubleConsumer set) {
        g.fill(x1, y, x2, y + 13, DIM);
        g.fill(x1, y, x1 + (int) Math.round((x2 - x1) * fraction), y + 13, ACCENT);
        g.drawCenteredString(font, label, (x1 + x2) / 2, y + 3, TEXT);
        hit(id, x1, y, x2, y + 13, null, mouseX -> set.accept((mouseX - x1) / (x2 - x1)));
    }

    private int testPanel(GuiGraphics g, int x, int right, int y) {
        Testing testing = GrimTestClient.testing();
        var session = GrimTestClient.session();
        String server = !session.bridge() ? "Server plugin: not connected (results will be inconclusive)"
                : "Server plugin: connected, GrimAC " + (session.grim() ? "running" : "missing");
        y = wrapped(g, server, x, right, y, session.bridge() ? TEXT : RED);
        if (!testing.status().isEmpty()) y = wrapped(g, testing.status(), x, right, y, 0xFFFFDD55);
        for (Testing.Scenario s : Testing.Scenario.values()) {
            button(g, "test." + s.name(), s.title, x, y, right - x, 16, DIM, () -> {
                super.onClose();
                testing.run(s);
            });
            y += 18;
        }
        button(g, "test.export", "Export report", x, y, right - x, 16, ACCENT, testing::export);
        y += 20;
        List<TestRecord> records = testing.history().records();
        for (int i = records.size() - 1; i >= Math.max(0, records.size() - 5); i--) {
            TestRecord r = records.get(i);
            y = wrapped(g, r.verdict + "  " + r.scenario + " - " + r.reason, x, right, y, MUTED);
        }
        return y + 4;
    }

    private int wrapped(GuiGraphics g, String text, int x, int right, int y, int colour) {
        for (var line : font.split(Component.literal(text), right - x)) {
            g.drawString(font, line, x, y + 1, colour);
            y += 10;
        }
        return y + 2;
    }

    private static String keyName(int key) {
        return key == Module.NO_KEY ? "none" : InputConstants.Type.KEYSYM.getOrCreate(key).getDisplayName().getString();
    }

    /** Centre of a control from the last frame, so automated tests can click it like a finger would. */
    public int[] locate(String id) {
        for (Hit h : hits) {
            if (h.id.equals(id)) return new int[]{(h.x1 + h.x2) / 2, (h.y1 + h.y2) / 2};
        }
        return null;
    }

    private Hit at(double x, double y) {
        for (int i = hits.size() - 1; i >= 0; i--) {
            if (hits.get(i).contains(x, y)) return hits.get(i);
        }
        return null;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        setFocused(null);
        pressY = event.y();
        scrolling = false;
        pressed = at(event.x(), event.y());
        if (pressed != null && pressed.drag != null) {
            dragging = pressed;
            dragging.drag.accept(event.x());
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (dragging != null) {
            dragging.drag.accept(event.x());
            return true;
        }
        if (pressY >= listTop && (scrolling || Math.abs(event.y() - pressY) > 4)) {
            scrolling = true;
            scroll = Math.max(0, Math.min(maxScroll, scroll - dragY));
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (!scrolling && dragging == null && pressed != null && pressed.contains(event.x(), event.y())) {
            pressed.tap.run();
        }
        pressed = null;
        dragging = null;
        scrolling = false;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = Math.max(0, Math.min(maxScroll, scroll - scrollY * 20));
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (binding != null) {
            binding.setKey(event.key() == GLFW.GLFW_KEY_ESCAPE ? Module.NO_KEY : event.key());
            binding = null;
            return true;
        }
        if (event.key() == GLFW.GLFW_KEY_RIGHT_SHIFT && !(getFocused() instanceof EditBox)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }
}

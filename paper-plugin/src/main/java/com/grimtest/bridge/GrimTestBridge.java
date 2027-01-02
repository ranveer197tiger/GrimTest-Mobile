package com.grimtest.bridge;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class GrimTestBridge extends JavaPlugin implements Listener, PluginMessageListener {
    private static final String CHANNEL = "grimtest:bridge";

    private static final class Window {
        final String id;
        int swings;
        int moves;

        Window(String id) {
            this.id = id;
        }
    }

    private final Set<UUID> testers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Window> windows = new ConcurrentHashMap<>();
    private String hook = "none";

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getMessenger().registerOutgoingPluginChannel(this, CHANNEL);
        getServer().getMessenger().registerIncomingPluginChannel(this, CHANNEL, this);
        getServer().getPluginManager().registerEvents(this, this);
        hook = GrimHook.attach(this);
        getLogger().info("GrimAC violation hook: " + hook);
    }

    private boolean authorised(Player p) {
        return getConfig().getBoolean("authorize-everyone") || p.hasPermission("grimtest.use");
    }

    /** Unknown permissions default to ops in Bukkit, so only an explicit grant counts. */
    private static boolean exempt(Player p) {
        return p.isPermissionSet("grim.exempt") && p.hasPermission("grim.exempt");
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] data) {
        if (!CHANNEL.equals(channel) || data.length > 2048) return;
        try {
            int offset = 0;
            while (offset < data.length && (data[offset++] & 0x80) != 0) {
                if (offset > 3) return;
            }
            JsonObject in = JsonParser.parseString(new String(data, offset, data.length - offset, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            String type = in.get("type").getAsString();
            if (type.equals("hello")) {
                JsonObject out = message("welcome");
                out.addProperty("authorized", authorised(player));
                out.addProperty("grim", Bukkit.getPluginManager().isPluginEnabled("GrimAC"));
                out.addProperty("hook", !hook.equals("none"));
                out.addProperty("exempt", exempt(player));
                if (authorised(player)) testers.add(player.getUniqueId());
                send(player, out);
            } else if (authorised(player) && type.equals("test_begin")) {
                windows.put(player.getUniqueId(), new Window(in.get("id").getAsString()));
            } else if (authorised(player) && type.equals("test_end")) {
                Window w = windows.remove(player.getUniqueId());
                if (w == null || !w.id.equals(in.get("id").getAsString())) return;
                JsonObject out = message("observed");
                out.addProperty("id", w.id);
                out.addProperty("swings", w.swings);
                out.addProperty("moves", w.moves);
                out.addProperty("exempt", exempt(player));
                getLogger().info("test " + w.id + " by " + player.getName() + ": swings=" + w.swings + " moves=" + w.moves);
                send(player, out);
            }
        } catch (RuntimeException e) {
            getLogger().warning("Ignored a malformed message from " + player.getName());
        }
    }

    private static JsonObject message(String type) {
        JsonObject o = new JsonObject();
        o.addProperty("type", type);
        return o;
    }

    private void send(Player player, JsonObject json) {
        byte[] text = json.toString().getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream(text.length + 3);
        int length = text.length;
        while ((length & ~0x7F) != 0) {
            out.write((length & 0x7F) | 0x80);
            length >>>= 7;
        }
        out.write(length);
        out.writeBytes(text);
        player.sendPluginMessage(this, CHANNEL, out.toByteArray());
    }

    /** Safe to call from any thread. */
    void flag(String playerName, String check, double level, String verbose) {
        if (!isEnabled()) return;
        Bukkit.getScheduler().runTask(this, () -> {
            Player p = Bukkit.getPlayerExact(playerName);
            getLogger().info("flag " + playerName + " " + check + " vl=" + level);
            if (p == null || !testers.contains(p.getUniqueId())) return;
            JsonObject out = message("violation");
            out.addProperty("check", check);
            out.addProperty("vl", level);
            out.addProperty("verbose", verbose.length() > 200 ? verbose.substring(0, 200) : verbose);
            send(p, out);
        });
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof ConsoleCommandSender) || args.length < 4 || !args[0].equals("flag")) return false;
        try {
            hook = hook.equals("none") ? "command" : hook;
            flag(args[1], args[2], Double.parseDouble(args[3]),
                    String.join(" ", java.util.Arrays.copyOfRange(args, 4, args.length)));
        } catch (NumberFormatException e) {
            return false;
        }
        return true;
    }

    @EventHandler
    public void onSwing(PlayerAnimationEvent e) {
        Window w = windows.get(e.getPlayer().getUniqueId());
        if (w != null) w.swings++;
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        Window w = windows.get(e.getPlayer().getUniqueId());
        if (w != null) w.moves++;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        testers.remove(e.getPlayer().getUniqueId());
        windows.remove(e.getPlayer().getUniqueId());
    }
}

package com.grimtest.mobile.client;

import com.grimtest.mobile.core.ConfigManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * Decides where combat automation and ESP may run: private singleplayer, a server whose GrimTest
 * plugin granted permission, or a server the person has marked as allowing cheats. Off by default.
 */
public final class Access {
    private final Path file;
    private final Set<String> marked = new TreeSet<>();
    private boolean allowed;

    Access(Path dir) {
        file = dir.resolve("cheats-allowed-servers.txt");
        try {
            if (Files.exists(file)) Files.readAllLines(file).forEach(l -> {
                if (!l.isBlank()) marked.add(l.trim().toLowerCase(Locale.ROOT));
            });
        } catch (IOException e) {
            GrimTestClient.LOG.warn("Could not read the server list; no server is marked", e);
        }
    }

    public boolean allowed() {
        return allowed;
    }

    public String currentServer() {
        ServerData data = Minecraft.getInstance().getCurrentServer();
        return data == null ? null : data.ip.trim().toLowerCase(Locale.ROOT);
    }

    public boolean marked() {
        String server = currentServer();
        return server != null && marked.contains(server);
    }

    public void toggleMarked() {
        String server = currentServer();
        if (server == null) return;
        if (!marked.remove(server)) marked.add(server);
        try {
            ConfigManager.writeAtomic(file, String.join("\n", marked));
        } catch (IOException e) {
            GrimTestClient.LOG.warn("Could not save the server list", e);
        }
        update();
    }

    public String reason() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return "Not in a world";
        if (mc.getSingleplayerServer() != null && !mc.getSingleplayerServer().isPublished()) return "Singleplayer";
        if (GrimTestClient.session().authorized()) return "Server plugin permission";
        return marked() ? "You marked this server: cheats allowed" : "Locked on this server";
    }

    void update() {
        Minecraft mc = Minecraft.getInstance();
        allowed = mc.player != null
                && (mc.getSingleplayerServer() != null && !mc.getSingleplayerServer().isPublished()
                || GrimTestClient.session().authorized() || marked());
    }
}

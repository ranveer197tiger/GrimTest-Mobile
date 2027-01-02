package com.grimtest.bridge;

import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * Subscribes to GrimAC flags by reflection, so one jar works across GrimAC API generations:
 * the platform event bus first, then the older Bukkit event.
 */
final class GrimHook {
    private GrimHook() {
    }

    static String attach(GrimTestBridge plugin) {
        Plugin grim = Bukkit.getPluginManager().getPlugin("GrimAC");
        if (grim == null) return "none";
        ClassLoader loader = grim.getClass().getClassLoader();
        try {
            Object api = type(loader, "ac.grim.grimac.api.GrimAPIProvider").getMethod("get").invoke(null);
            Object bus = type(loader, "ac.grim.grimac.api.GrimAbstractAPI").getMethod("getEventBus").invoke(api);
            Class<?> listenerType = type(loader, "ac.grim.grimac.api.event.GrimEventListener");
            Class<?> flagType = type(loader, "ac.grim.grimac.api.event.events.FlagEvent");
            Object listener = Proxy.newProxyInstance(loader, new Class<?>[]{listenerType}, (proxy, method, args) ->
                    switch (method.getName()) {
                        case "handle" -> {
                            report(plugin, loader, args[0]);
                            yield null;
                        }
                        case "equals" -> proxy == args[0];
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "toString" -> "GrimTestBridge flag listener";
                        default -> null;
                    });
            type(loader, "ac.grim.grimac.api.event.EventBus")
                    .getMethod("subscribe", Object.class, Class.class, listenerType)
                    .invoke(bus, plugin, flagType, listener);
            return "api";
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            plugin.getLogger().info("GrimAC event bus not usable (" + e + "); trying the Bukkit event");
        }
        try {
            Class<? extends Event> legacy = type(loader, "ac.grim.grimac.api.events.FlagEvent").asSubclass(Event.class);
            Bukkit.getPluginManager().registerEvent(legacy, new Listener() { }, EventPriority.MONITOR,
                    (listener, event) -> {
                        if (legacy.isInstance(event)) report(plugin, loader, event);
                    }, plugin);
            return "bukkit";
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            plugin.getLogger().warning("No GrimAC hook (" + e + "). Use the punishments.yml command instead.");
            return "none";
        }
    }

    private static Class<?> type(ClassLoader loader, String name) throws ClassNotFoundException {
        return Class.forName(name, true, loader);
    }

    private static void report(GrimTestBridge plugin, ClassLoader loader, Object event) {
        try {
            Object user = event.getClass().getMethod("getUser").invoke(event);
            Object check = event.getClass().getMethod("getCheck").invoke(event);
            String verbose = String.valueOf(event.getClass().getMethod("getVerbose").invoke(event));
            Class<?> userType = type(loader, "ac.grim.grimac.api.GrimUser");
            Method name = userType.getMethod("getName");
            Class<?> checkType = type(loader, "ac.grim.grimac.api.AbstractCheck");
            plugin.flag((String) name.invoke(user), (String) checkType.getMethod("getCheckName").invoke(check),
                    (double) checkType.getMethod("getViolations").invoke(check), verbose);
        } catch (ReflectiveOperationException | RuntimeException e) {
            plugin.getLogger().warning("Could not read a GrimAC flag: " + e);
        }
    }
}

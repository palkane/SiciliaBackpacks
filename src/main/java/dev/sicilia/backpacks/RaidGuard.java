package dev.sicilia.backpacks;

import java.lang.reflect.Method;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;

/** Refuses backpack use inside WasteCity raids/tutorials. World whitelist is applied separately. */
public final class RaidGuard {
    private static volatile boolean enabled = true;
    private static Method phaseMethod;
    private static boolean resolved;

    private RaidGuard() {
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static boolean inRaid(Player p) {
        Object phase = phase(p);
        return "raid".equals(phase) || "tutorial".equals(phase) || "preparing".equals(phase)
                || "switching".equals(phase);
    }

    /** Out on an expedition run itself (not the tutorial or the hand-off), where double-tap F opens the raid map. */
    public static boolean inRun(Player p) {
        return "raid".equals(phase(p));
    }

    private static Object phase(Player p) {
        if (!enabled || Bukkit.getPluginManager().getPlugin("SiciliaWasteCity") == null) {
            return null;
        }
        try {
            if (!resolved) {
                Class<?> api = Class.forName("cn.sicilia.wc.expedition.KitApi");
                phaseMethod = api.getMethod("phase", String.class);
                resolved = true;
            }
            return phaseMethod == null ? null : phaseMethod.invoke(null, p.getUniqueId().toString());
        } catch (Throwable t) {
            return null;
        }
    }

    public static boolean worldAllowed(Player p, java.util.List<String> allowed) {
        if (allowed == null || allowed.isEmpty()) {
            return true;
        }
        World w = p.getWorld();
        for (String name : allowed) {
            if (w.getName().equals(name) || w.getName().startsWith(name)) {
                return true;
            }
        }
        return false;
    }
}

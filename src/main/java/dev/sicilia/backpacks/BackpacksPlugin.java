package dev.sicilia.backpacks;

import java.util.List;
import org.bukkit.plugin.java.JavaPlugin;

public final class BackpacksPlugin extends JavaPlugin {
    private BackpackGui gui;
    private SwapListener swapListener;
    private DyeMenu dyeMenu;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        List<String> allowed = getConfig().getStringList("allowed-worlds");
        boolean raidGuard = getConfig().getBoolean("raid-guard", true);
        long doubleTapMs = getConfig().getLong("double-tap-ms", 350L);

        RaidGuard.setEnabled(raidGuard);

        gui = new BackpackGui(this);
        getServer().getPluginManager().registerEvents(gui, this);

        swapListener = new SwapListener(this);
        swapListener.setWindow(doubleTapMs);
        getServer().getPluginManager().registerEvents(swapListener, this);

        getServer().getPluginManager().registerEvents(new CraftListener(), this);

        dyeMenu = new DyeMenu(this);
        getServer().getPluginManager().registerEvents(dyeMenu, this);


        var cmd = getCommand("backpack");
        if (cmd != null) {
            cmd.setExecutor(new BackpackCommand(this));
        }

        getLogger().info("SiciliaBackpacks enabled — tiers 1-6, worlds=" + allowed
                + ", raidGuard=" + raidGuard);
    }

    @Override
    public void onDisable() {
        if (gui != null) gui.closeAll();
        getLogger().info("SiciliaBackpacks disabled");
    }

    public BackpackGui gui() {
        return gui;
    }

    public DyeMenu dyeMenu() {
        return dyeMenu;
    }

    public List<String> allowedWorlds() {
        return getConfig().getStringList("allowed-worlds");
    }
}

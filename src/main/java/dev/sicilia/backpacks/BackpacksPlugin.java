package dev.sicilia.backpacks;

import java.util.List;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

public final class BackpacksPlugin extends JavaPlugin {
    /** 配饰栏背部槽的 id。 */
    public static final String ACCESSORY_SLOT = "back";

    private BackpackGui gui;
    private SwapListener swapListener;
    private DyeMenu dyeMenu;
    private BackDisplay backDisplay;
    private UpgradeEffects effects;

    UpgradeEffects effects() {
        return effects;
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();

        List<String> allowed = getConfig().getStringList("allowed-worlds");
        boolean raidGuard = getConfig().getBoolean("raid-guard", true);
        long doubleTapMs = getConfig().getLong("double-tap-ms", 350L);

        RaidGuard.setEnabled(raidGuard);

        if (!AccessoryBridge.available()) {
            getLogger().warning("未检测到配饰栏（SiciliaAccessories），背部槽里的背包无法打开或显示");
        }

        gui = new BackpackGui(this);
        getServer().getPluginManager().registerEvents(gui, this);

        swapListener = new SwapListener(this);
        swapListener.setWindow(doubleTapMs);
        getServer().getPluginManager().registerEvents(swapListener, this);

        getServer().getPluginManager().registerEvents(new CraftListener(), this);

        dyeMenu = new DyeMenu(this);
        getServer().getPluginManager().registerEvents(new BackpackInteraction(this), this);

        backDisplay = new BackDisplay(this);
        effects = new UpgradeEffects(this);
        getServer().getPluginManager().registerEvents(effects, this);

        var cmd = getCommand("backpack");
        if (cmd != null) {
            cmd.setExecutor(new BackpackCommand(this));
        }

        getLogger().info("SiciliaBackpacks enabled — tiers 1-6, worlds=" + allowed
                + ", raidGuard=" + raidGuard + ", accessories=" + AccessoryBridge.available());
    }

    @Override
    public void onDisable() {
        if (dyeMenu != null) dyeMenu.closeAll();
        if (effects != null) effects.stop();
        if (gui != null) gui.closeAll();
        if (backDisplay != null) backDisplay.shutdown();
        getLogger().info("SiciliaBackpacks disabled");
    }

    public BackpackGui gui() {
        return gui;
    }

    public DyeMenu dyeMenu() {
        return dyeMenu;
    }

    public BackDisplay backDisplay() {
        return backDisplay;
    }

    public List<String> allowedWorlds() {
        return getConfig().getStringList("allowed-worlds");
    }

    /** 背栏里的背包（供命令与测试）。 */
    public ItemStack equippedBag(Player player) {
        ItemStack bag = AccessoryBridge.equipped(player);
        return BagStore.tier(bag) > 0 ? bag : null;
    }
}

package dev.sicilia.backpacks;

import java.util.List;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

public final class BackpacksPlugin extends JavaPlugin {
    /** 配饰栏背部槽的 id。 */
    public static final String ACCESSORY_SLOT = "back";

    private BackpackConfig config;
    private BackpackGui gui;
    private DyeMenu dyeMenu;
    private BackDisplay backDisplay;
    private UpgradeEffects effects;

    UpgradeEffects effects() {
        return effects;
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        apply(readConfig());

        if (!AccessoryBridge.available()) {
            getLogger().warning("未检测到配饰栏（SiciliaAccessories），背部槽里的背包无法打开或显示");
        }

        gui = new BackpackGui(this);
        getServer().getPluginManager().registerEvents(gui, this);

        getServer().getPluginManager().registerEvents(new SwapListener(this), this);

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

        getLogger().info("SiciliaBackpacks enabled — tiers 1-6, worlds=" + config.allowedWorlds()
                + ", raidGuard=" + config.raidGuard() + ", accessories=" + AccessoryBridge.available());
    }

    @Override
    public void onDisable() {
        if (dyeMenu != null) dyeMenu.closeAll();
        if (effects != null) effects.stop();
        if (gui != null) gui.closeAll();
        if (backDisplay != null) backDisplay.shutdown();
        getLogger().info("SiciliaBackpacks disabled");
    }

    private BackpackConfig readConfig() {
        return BackpackConfig.read(getDataFolder().toPath().resolve("config.yml"), getResource("config.yml"));
    }

    private void apply(BackpackConfig next) {
        config = next;
        RaidGuard.setEnabled(next.raidGuard());
    }

    /** Refuses a broken file as a whole; windows that are open keep the config they were opened with. */
    void reload() {
        apply(readConfig());
    }

    BackpackConfig config() {
        return config;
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
        return config.allowedWorlds();
    }

    /** 背栏里的背包（供命令与测试）。 */
    public ItemStack equippedBag(Player player) {
        ItemStack bag = AccessoryBridge.equipped(player);
        return BagStore.tier(bag) > 0 ? bag : null;
    }
}

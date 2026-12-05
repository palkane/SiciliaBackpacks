package dev.sicilia.backpacks;

import java.util.List;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

public final class BackpacksPlugin extends JavaPlugin implements Listener {
    /** 配饰栏背部槽的 id。 */
    public static final String ACCESSORY_SLOT = "back";

    private BackpackGui gui;
    private SwapListener swapListener;
    private DyeMenu dyeMenu;
    private BackDisplay backDisplay;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        List<String> allowed = getConfig().getStringList("allowed-worlds");
        boolean raidGuard = getConfig().getBoolean("raid-guard", true);
        long doubleTapMs = getConfig().getLong("double-tap-ms", 350L);

        RaidGuard.setEnabled(raidGuard);

        if (AccessoryBridge.available()) {
            AccessoryBridge.registerBackpackCategory();
        } else {
            getLogger().warning("未检测到配饰栏（SiciliaAccessories），背包不能放进背部槽");
        }

        gui = new BackpackGui(this);
        getServer().getPluginManager().registerEvents(gui, this);

        swapListener = new SwapListener(this);
        swapListener.setWindow(doubleTapMs);
        getServer().getPluginManager().registerEvents(swapListener, this);

        getServer().getPluginManager().registerEvents(new CraftListener(), this);

        dyeMenu = new DyeMenu(this);
        getServer().getPluginManager().registerEvents(dyeMenu, this);

        backDisplay = new BackDisplay(this);
        getServer().getPluginManager().registerEvents(this, this);

        var cmd = getCommand("backpack");
        if (cmd != null) {
            cmd.setExecutor(new BackpackCommand(this));
        }

        getLogger().info("SiciliaBackpacks enabled — tiers 1-6, worlds=" + allowed
                + ", raidGuard=" + raidGuard + ", accessories=" + AccessoryBridge.available());
    }

    @Override
    public void onDisable() {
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

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        backDisplay.refresh(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        backDisplay.forget(event.getPlayer());
    }

    /** 背栏里的背包（供命令与测试）。 */
    public ItemStack equippedBag(Player player) {
        ItemStack bag = AccessoryBridge.equipped(player);
        return BagStore.tier(bag) > 0 ? bag : null;
    }
}

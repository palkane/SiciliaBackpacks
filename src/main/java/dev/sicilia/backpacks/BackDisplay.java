package dev.sicilia.backpacks;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * 背包放在配饰栏背部槽时，借 HMCCosmetics 的背部装饰把背包外观（档位与染色，不含内容）显示在玩家背上。
 * 玩家自己的背部装饰、废城出征背包等别的临时装饰优先；未装 HMCCosmetics 时不显示。
 */
final class BackDisplay {

    private final BackpacksPlugin plugin;
    private HmccBack hmcc;
    private boolean enabled;

    BackDisplay(BackpacksPlugin plugin) {
        this.plugin = plugin;
        enabled = plugin.getConfig().getBoolean("back-display.enabled", true);
        if (Bukkit.getPluginManager().isPluginEnabled("HMCCosmetics")) hmcc = new HmccBack();
        else plugin.getLogger().info("未装 HMCCosmetics，背包不会显示在背上");
        Bukkit.getScheduler().runTaskTimer(plugin, this::poll, 10L, 5L);
    }

    /** 每 5 tick 核对一次背栏内容、副本状态与装饰品状态（HMCCosmetics 进服后才载入玩家数据）。 */
    private void poll() {
        for (Player player : Bukkit.getOnlinePlayers()) refresh(player);
    }

    /** 背栏或染色变化后立即刷新。 */
    void refresh(Player player) {
        if (player.isOnline()) show(player, bagOnBack(player));
    }

    void shutdown() {
        for (Player player : Bukkit.getOnlinePlayers()) show(player, null);
    }

    private void show(Player player, ItemStack bag) {
        HmccBack hook = hmcc;
        if (hook == null) return;
        try {
            hook.show(player, bag == null ? null : BagStore.displayCopy(bag));
        } catch (RuntimeException | LinkageError error) {
            hmcc = null;
            plugin.getLogger().warning("HMCCosmetics 背部显示失败，已停用：" + error);
        }
    }

    /** 背栏里的背包；关闭显示、副本或非主世界里返回 null。 */
    private ItemStack bagOnBack(Player player) {
        if (!enabled || !AccessoryBridge.available()) return null;
        if (!RaidGuard.worldAllowed(player, plugin.allowedWorlds())) return null;
        if (RaidGuard.inRaid(player)) return null;
        ItemStack bag = AccessoryBridge.equipped(player);
        return BagStore.tier(bag) > 0 ? bag : null;
    }
}

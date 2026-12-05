package dev.sicilia.backpacks;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/** Double-tap F (swap hands) within the configured window opens the backpack in the main hand. */
public final class SwapListener implements Listener {
    private final Plugin plugin;
    private final Map<UUID, Long> lastSwap = new HashMap<>();
    private long windowMs = 350;

    public SwapListener(Plugin plugin) {
        this.plugin = plugin;
    }

    public void setWindow(long ms) {
        this.windowMs = ms;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        ItemStack main = e.getMainHandItem();
        if (main == null || BagStore.tier(main) == 0) {
            lastSwap.remove(p.getUniqueId());
            return;
        }
        long now = System.currentTimeMillis();
        Long prev = lastSwap.put(p.getUniqueId(), now);
        if (prev != null && (now - prev) <= windowMs) {
            e.setCancelled(true);
            lastSwap.remove(p.getUniqueId());
            List<String> allowed = ((BackpacksPlugin) plugin).allowedWorlds();
            if (!RaidGuard.worldAllowed(p, allowed)) {
                p.sendMessage(Component.text("背包只能在主世界使用", NamedTextColor.RED));
                return;
            }
            if (RaidGuard.inRaid(p)) {
                p.sendMessage(Component.text("副本里不能打开随身背包", NamedTextColor.RED));
                return;
            }
            int slot = p.getInventory().getHeldItemSlot();
            ((BackpacksPlugin) plugin).gui().open(p, slot);
        }
    }
}

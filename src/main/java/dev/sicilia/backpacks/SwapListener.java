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

/** Double-tap F (swap hands) within the configured window opens the held backpack or the one in the accessory back slot. */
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
        boolean inHand = main != null && BagStore.tier(main) > 0;
        boolean equipped = !inHand && AccessoryBridge.available()
                && BagStore.tier(AccessoryBridge.equipped(p)) > 0;
        if (!inHand && !equipped) {
            lastSwap.remove(p.getUniqueId());
            return;
        }
        long now = System.currentTimeMillis();
        Long prev = lastSwap.put(p.getUniqueId(), now);
        if (prev == null || (now - prev) > windowMs) {
            return;
        }
        lastSwap.remove(p.getUniqueId());
        if (!guarded(p)) {
            e.setCancelled(true);
            return;
        }
        boolean opened = inHand
                ? bang().gui().open(p, p.getInventory().getHeldItemSlot())
                : bang().gui().openAccessory(p);
        if (opened) {
            e.setCancelled(true);
        }
    }

    private BackpacksPlugin bang() {
        return (BackpacksPlugin) plugin;
    }

    /** 世界与副本限制；不通过时已给玩家提示。 */
    private boolean guarded(Player p) {
        List<String> allowed = bang().allowedWorlds();
        if (!RaidGuard.worldAllowed(p, allowed)) {
            p.sendMessage(Component.text("背包只能在主世界使用", NamedTextColor.RED));
            return false;
        }
        if (RaidGuard.inRaid(p)) {
            p.sendMessage(Component.text("副本里不能打开随身背包", NamedTextColor.RED));
            return false;
        }
        return true;
    }
}

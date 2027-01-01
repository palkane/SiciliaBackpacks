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
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/** Double-tap F (swap hands) within the configured window opens the held backpack or the one in the accessory back slot; inside an expedition run the gesture belongs to the WasteCity raid map, and with the {@link #WHEEL} mark to the shortcut wheel. */
public final class SwapListener implements Listener {
    private final Plugin plugin;
    private final Map<UUID, Tap> lastSwap = new HashMap<>();

    private record Tap(long time, int slot, ItemStack main, ItemStack off, int backIndex, ItemStack back) {
        boolean matches(Player p, boolean swapped) {
            var inv = p.getInventory();
            return inv.getHeldItemSlot() == slot
                    && (swapped ? off : main).equals(inv.getItemInMainHand())
                    && (swapped ? main : off).equals(inv.getItemInOffHand())
                    && (back == null || (AccessoryBridge.index(p) == backIndex
                            && back.equals(AccessoryBridge.equipped(p, backIndex))));
        }
    }

    public SwapListener(Plugin plugin) {
        this.plugin = plugin;
    }

    /** 玩家身上的标记：双击 F 归快捷轮盘（由 Skript 在每次换手时更新）。 */
    static final String WHEEL = "sicilia_wheel";
    /** 副手在玩家背包里的格号。 */
    static final int OFF_HAND_SLOT = 40;

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        Tap first = lastSwap.remove(p.getUniqueId());
        if (e.isCancelled() || RaidGuard.inRun(p) || p.hasMetadata(WHEEL)) return;

        long now = System.currentTimeMillis();
        if (first != null && now - first.time() <= bang().config().doubleTapMs() && first.matches(p, true)) {
            // 两次原版交换互相抵消；事件返回后才会换回，开窗绑定来源格必须再晚一步。
            plugin.getServer().getScheduler().runTask(plugin, () -> openAfterSwap(p, first));
            return;
        }

        var inv = p.getInventory();
        ItemStack main = inv.getItemInMainHand();
        ItemStack off = inv.getItemInOffHand();
        int index = -1;
        ItemStack back = null;
        if (BagStore.tier(main) <= 0 && BagStore.tier(off) <= 0) {
            index = AccessoryBridge.index(p);
            if (index < 0) return;
            back = AccessoryBridge.equipped(p, index);
            if (BagStore.tier(back) <= 0) return;
        }
        lastSwap.put(p.getUniqueId(), new Tap(now, inv.getHeldItemSlot(), main.clone(), off.clone(),
                index, back == null ? null : back.clone()));
    }

    private void openAfterSwap(Player p, Tap first) {
        if (!p.isOnline() || p.isDead() || RaidGuard.inRun(p)) return;
        InventoryType view = p.getOpenInventory().getType();
        if (view != InventoryType.CRAFTING && view != InventoryType.CREATIVE) return;
        if (!first.matches(p, false) || !guarded(p)) return;
        if (first.back() != null) {
            bang().gui().openAccessory(p);
        } else {
            // 双手各有包时沿用第二按前的主手优先，该包换回后在副手。
            bang().gui().open(p, BagStore.tier(first.off()) > 0 ? OFF_HAND_SLOT : first.slot());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        lastSwap.remove(e.getPlayer().getUniqueId());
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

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

/** Double-tap F (swap hands) within the configured window opens the held backpack or the one in the accessory back slot; inside an expedition run the gesture belongs to the WasteCity raid map. */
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

    /** 副手在玩家背包里的格号。 */
    static final int OFF_HAND_SLOT = 40;

    @EventHandler(priority = EventPriority.HIGH)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        // 出征副本里双击 F 归废城地图（SiciliaWasteCity FieldMap），背包在副本里本来也打不开，这里不抢这个手势
        if (RaidGuard.inRun(p)) {
            lastSwap.remove(p.getUniqueId());
            return;
        }
        // 事件里的 getMainHandItem() 是“将要换到主手”的物品（即当前副手），这里要看两只手当前实际拿着什么
        int handSlot = handSlot(p);
        boolean equipped = handSlot < 0 && AccessoryBridge.available()
                && BagStore.tier(AccessoryBridge.equipped(p)) > 0;
        if (handSlot < 0 && !equipped) {
            lastSwap.remove(p.getUniqueId());
            return;
        }
        long now = System.currentTimeMillis();
        Long prev = lastSwap.put(p.getUniqueId(), now);
        if (prev == null || (now - prev) > windowMs) {
            return;
        }
        lastSwap.remove(p.getUniqueId());
        e.setCancelled(true);
        if (!guarded(p)) {
            return;
        }
        // 第一次按 F 已把背包换到另一只手，第二次按下时就打开它现在所在的那只手
        if (handSlot >= 0) {
            bang().gui().open(p, handSlot);
        } else {
            bang().gui().openAccessory(p);
        }
    }

    private static int handSlot(Player p) {
        if (BagStore.tier(p.getInventory().getItemInMainHand()) > 0) {
            return p.getInventory().getHeldItemSlot();
        }
        if (BagStore.tier(p.getInventory().getItemInOffHand()) > 0) {
            return OFF_HAND_SLOT;
        }
        return -1;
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

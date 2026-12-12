package dev.sicilia.backpacks;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;

/**
 * 升级配方（CraftEngine 的“旧背包 + 材料 → 高一档背包”）产出的是全新物品；
 * 这里把旧背包的内容、拓展、身份和染色带到结果上，否则升级会清空背包。
 * CraftEngine 在 NORMAL 设置结果，这里在 HIGHEST 之后改写。
 */
final class CraftListener implements Listener {

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepare(PrepareItemCraftEvent e) {
        CraftingInventory inv = e.getInventory();
        ItemStack result = inv.getResult();
        Tier target = BagStore.tierOf(result);
        if (target == null) {
            return;
        }
        ItemStack source = null;
        for (ItemStack item : inv.getMatrix()) {
            if (BagStore.tier(item) > 0) {
                if (source != null) {
                    inv.setResult(null);
                    return;
                }
                source = item;
            }
        }
        if (source == null) {
            return;
        }
        int used;
        try {
            used = BagStore.usedLength(source);
            BagStore.modules(BagStore.moduleData(source), target);
        } catch (BagStore.BagDataException ex) {
            inv.setResult(null);
            return;
        }
        if (used > target.capacity()) {
            inv.setResult(null);
            return;
        }
        ItemStack upgraded = BackpackColors.ensure(BagStore.carryOver(source, result), target);
        inv.setResult(upgraded);
    }
}

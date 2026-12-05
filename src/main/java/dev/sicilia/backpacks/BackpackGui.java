package dev.sicilia.backpacks;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;

/** Opens the backpack inventory window and handles click/close persistence. */
public final class BackpackGui implements Listener {
    /** 背包来源：玩家背包格子，或配饰栏某个槽位的子槽。 */
    public record Target(boolean accessory, int index) {
        public static Target inventory(int slot) {
            return new Target(false, slot);
        }

        public static Target accessory(int slotId) {
            return new Target(true, slotId);
        }
    }

    private final Plugin plugin;
    private final Map<UUID, Target> openTarget = new HashMap<>();

    public BackpackGui(Plugin plugin) {
        this.plugin = plugin;
    }

    public boolean open(Player p, int invSlot) {
        return open(p, Target.inventory(invSlot));
    }

    public boolean open(Player p, Target target) {
        ItemStack bag = read(p, target);
        Tier tier = BagStore.tierOf(bag);
        if (tier == null) {
            return false;
        }
        bag = BackpackColors.ensure(bag, tier);
        LoreBuilder.apply(bag, tier);
        bag = BagStore.bindId(bag);
        write(p, target, bag);

        int rows = tier.rows;
        Component title = Component.text("[背包] " + tier.name, NamedTextColor.GOLD)
                .decoration(TextDecoration.ITALIC, false);
        Inventory inv = Bukkit.createInventory(new BackpackHolder(), rows * 9, title);

        List<ItemStack> contents = BagStore.contents(bag, tier.capacity());
        for (int i = 0; i < contents.size(); i++) {
            if (contents.get(i) != null) {
                inv.setItem(i, contents.get(i));
            }
        }

        openTarget.put(p.getUniqueId(), target);
        p.openInventory(inv);
        return true;
    }

    /** 打开配饰栏背部槽里的背包。 */
    public boolean openAccessory(Player p) {
        if (!AccessoryBridge.available()) {
            return false;
        }
        int index = AccessoryBridge.index(p);
        if (index < 0) {
            return false;
        }
        return open(p, Target.accessory(index));
    }

    private ItemStack read(Player p, Target target) {
        if (!target.accessory()) {
            return target.index() < 0 ? null : p.getInventory().getItem(target.index());
        }
        return AccessoryBridge.equipped(p, target.index());
    }

    private void write(Player p, Target target, ItemStack bag) {
        if (!target.accessory()) {
            p.getInventory().setItem(target.index(), bag);
            return;
        }
        AccessoryBridge.equip(p, target.index(), bag);
        if (plugin instanceof BackpacksPlugin backpacks) {
            backpacks.backDisplay().refresh(p);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        boolean isBackpack = e.getInventory().getHolder() instanceof BackpackHolder;
        boolean isPlayer = e.getClickedInventory() instanceof PlayerInventory;

        if (!isBackpack && !isPlayer) {
            return;
        }
        if (!isBackpack) {
            return;
        }
        if (!(e.getView().getTopInventory().getHolder() instanceof BackpackHolder)) {
            return;
        }
        if (isPlayer) {
            return;
        }
        ItemStack clicked = e.getCurrentItem();
        if (clicked != null && BagStore.tier(clicked) > 0) {
            e.setCancelled(true);
            p.sendMessage(Component.text("背包不能放进背包", NamedTextColor.RED));
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof BackpackHolder)) {
            return;
        }
        for (ItemStack item : e.getNewItems().values()) {
            if (item != null && BagStore.tier(item) > 0) {
                e.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof BackpackHolder)) {
            return;
        }
        if (!(e.getPlayer() instanceof Player p)) {
            return;
        }
        UUID uid = p.getUniqueId();
        Target target = openTarget.remove(uid);
        if (target == null) {
            return;
        }
        ItemStack bag = read(p, target);
        if (bag == null || BagStore.tier(bag) == 0) {
            return;
        }
        Inventory inv = e.getInventory();
        int cap = inv.getSize();
        java.util.List<ItemStack> contents = new java.util.ArrayList<>();
        for (int i = 0; i < cap; i++) {
            contents.add(inv.getItem(i));
        }
        ItemStack updated = BagStore.store(bag, contents);
        Tier tier = BagStore.tierOf(updated);
        if (tier != null) {
            LoreBuilder.apply(updated, tier);
        }
        write(p, target, updated);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        openTarget.remove(e.getPlayer().getUniqueId());
    }
}

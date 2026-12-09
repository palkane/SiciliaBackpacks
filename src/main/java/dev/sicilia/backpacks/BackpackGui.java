package dev.sicilia.backpacks;

import dev.sicilia.backpacks.api.BackpackOpenEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;

/**
 * 背包窗口：打开时记下来源（玩家背包格或配饰背部槽）和背包身份，窗口开着时锁住来源格，
 * 关窗、死亡或插件停用时把窗口内容写回同一个背包。背包、潜影盒和 NBT 过大的书不能放进背包。
 * 内容存在物品上，所以来源背包一旦在窗口打开期间被移走就会刷物或丢物，来源格必须锁住。
 */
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

    private record Session(Target target, String bagId, Inventory inventory) {
    }

    /** 写回结果：写回后的背包（来源不在时为 null）与没能存进去、要还给玩家的物品。 */
    private record Outcome(ItemStack updated, List<ItemStack> returned) {
    }

    private final Plugin plugin;
    private final Map<UUID, Session> sessions = new HashMap<>();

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
        List<ItemStack> contents;
        try {
            contents = BagStore.contents(bag, tier.capacity());
        } catch (BagStore.BagDataException e) {
            plugin.getLogger().log(Level.WARNING, "背包内容损坏，拒绝打开：" + p.getName() + " " + BagStore.bagId(bag), e);
            p.sendMessage(Component.text("这个背包的数据无法读取，请联系管理员", NamedTextColor.RED));
            return true;
        }
        bag = BackpackColors.ensure(bag, tier);
        bag.editMeta(meta -> meta.lore(null));
        bag = BagStore.bindId(bag);
        write(p, target, bag);

        Inventory inv = Bukkit.createInventory(new BackpackHolder(), tier.rows * 9, title(tier, BackpackColors.read(bag)));
        for (int i = 0; i < contents.size(); i++) {
            if (contents.get(i) != null) {
                inv.setItem(i, contents.get(i));
            }
        }

        // 先开窗再登记：开窗会先关掉上一个窗口，旧会话要在那次关窗里按旧来源写回
        p.openInventory(inv);
        if (p.getOpenInventory().getTopInventory() != inv) {
            return true;
        }
        sessions.put(p.getUniqueId(), new Session(target, BagStore.bagId(bag), inv));
        Bukkit.getPluginManager().callEvent(new BackpackOpenEvent(p, tier.rows, target.accessory()));
        return true;
    }

    /** Each background layer (tools/backpack_gui.py) is 176 wide and advances 177 = width + 1. */
    static final int LAYER_ADVANCE = 177;

    /**
     * 窗口标题：先画 CraftEngine 字体图做整窗底图（五层，主体/翻盖/织带三层按背包染色着色），再写档名。
     * 标题从 (8, 6) 开始，先左移 8 对齐窗口左边；最后一层画完后退回到 x = 8 写字。字色按翻盖明暗取深或浅。
     * 没有 CraftEngine 或配置关闭贴图时只写档名。
     */
    Component title(Tier tier, int[] colors) {
        if (!plugin.getConfig().getBoolean("textured-window", true)
                || !Bukkit.getPluginManager().isPluginEnabled("CraftEngine")) {
            return Component.text("[背包] " + tier.name, NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false);
        }
        String image = "<image:siciliaitems:backpack_gui_r" + tier.rows + "_";
        String back = "<shift:-" + LAYER_ADVANCE + ">";
        String mm = "<!italic><white><shift:-8>" + image + "base>"
                + back + "<color:" + BackpackColors.hex(colors[0]) + ">" + image + "body>"
                + back + "<color:" + BackpackColors.hex(colors[1]) + ">" + image + "flap>"
                + back + "<color:" + BackpackColors.hex(colors[2]) + ">" + image + "web>"
                + back + "<white>" + image + "detail>"
                + "<shift:-" + (LAYER_ADVANCE - 8) + "><color:" + textColor(colors[1]) + ">" + tier.name;
        return MiniMessage.miniMessage().deserialize(mm);
    }

    /** 翻盖灰度图主色约 232/255，按着色后的亮度选深字或浅字。 */
    static String textColor(int flap) {
        double k = 232 / 255.0;
        double luma = (0.299 * ((flap >> 16) & 0xFF) + 0.587 * ((flap >> 8) & 0xFF) + 0.114 * (flap & 0xFF)) * k;
        return luma > 150 ? "#2B1A10" : "#F6EAD0";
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
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder() instanceof BackpackHolder) || !(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        Session session = sessions.get(p.getUniqueId());
        if (session != null && touchesSource(e, session.target())) {
            e.setCancelled(true);
            return;
        }
        String refusal = refusal(movedIntoTop(e, p, top));
        if (refusal != null) {
            e.setCancelled(true);
            p.sendMessage(Component.text(refusal, NamedTextColor.RED));
        }
    }

    /** 不能放进背包的物品给出原因，可以放返回 null：背包、潜影盒、NBT 过大的书。 */
    String refusal(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return null;
        }
        if (BagStore.tier(item) > 0) {
            return "背包不能放进背包";
        }
        if (Tag.SHULKER_BOXES.isTagged(item.getType())) {
            return "潜影盒不能放进背包";
        }
        Material type = item.getType();
        if ((type == Material.WRITTEN_BOOK || type == Material.WRITABLE_BOOK)
                && item.serializeAsBytes().length > plugin.getConfig().getInt("max-book-bytes", 8192)) {
            return "这本书内容太多，不能放进背包";
        }
        return null;
    }

    /** 点击、数字键、丢弃或副手交换会动到正在打开的那个背包所在的格子。 */
    private static boolean touchesSource(InventoryClickEvent e, Target target) {
        if (target.accessory()) {
            return false;
        }
        int src = target.index();
        if (e.getClickedInventory() instanceof PlayerInventory && e.getSlot() == src) {
            return true;
        }
        if (e.getClick() == ClickType.SWAP_OFFHAND) {
            return src == SwapListener.OFF_HAND_SLOT;
        }
        return e.getClick() == ClickType.NUMBER_KEY && e.getHotbarButton() == src;
    }

    /** 这次点击会放进背包窗口的物品（光标、Shift 移入、数字键、副手键），不放入返回 null。 */
    private static ItemStack movedIntoTop(InventoryClickEvent e, Player p, Inventory top) {
        boolean clickedTop = e.getRawSlot() >= 0 && e.getRawSlot() < top.getSize();
        if (!clickedTop) {
            return e.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY ? e.getCurrentItem() : null;
        }
        if (e.getClick() == ClickType.NUMBER_KEY) {
            return p.getInventory().getItem(e.getHotbarButton());
        }
        if (e.getClick() == ClickType.SWAP_OFFHAND) {
            return p.getInventory().getItemInOffHand();
        }
        return e.getCursor();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder() instanceof BackpackHolder)) {
            return;
        }
        String refusal = refusal(e.getOldCursor());
        if (refusal == null) {
            return;
        }
        for (int raw : e.getRawSlots()) {
            if (raw < top.getSize()) {
                e.setCancelled(true);
                e.getWhoClicked().sendMessage(Component.text(refusal, NamedTextColor.RED));
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof BackpackHolder) || !(e.getPlayer() instanceof Player p)) {
            return;
        }
        Session session = sessions.get(p.getUniqueId());
        if (session == null || session.inventory() != e.getInventory()) {
            return;
        }
        sessions.remove(p.getUniqueId());
        giveBack(p, persist(p, session).returned());
    }

    /**
     * 死亡时掉落列表在关窗（Reason.DEATH）之前就已生成，里面是窗口打开前的旧背包。
     * 这里先把窗口内容写回来源，再替换掉落里的同一个背包，避免拿出来的物品与旧背包一起掉落。
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getPlayer();
        Session session = sessions.remove(p.getUniqueId());
        if (session == null) {
            return;
        }
        Outcome outcome = persist(p, session);
        if (e.getKeepInventory()) {
            giveBack(p, outcome.returned());
        } else {
            e.getDrops().addAll(outcome.returned());
        }
        ItemStack updated = outcome.updated();
        if (updated == null) {
            return;
        }
        ListIterator<ItemStack> drops = e.getDrops().listIterator();
        while (drops.hasNext()) {
            if (session.bagId().equals(BagStore.bagId(drops.next()))) {
                drops.set(updated);
            }
        }
    }

    /** 插件停用（含关服，关服时插件先于踢人停用）前把所有开着的背包写回并关窗。 */
    public void closeAll() {
        for (Map.Entry<UUID, Session> entry : new ArrayList<>(sessions.entrySet())) {
            Player p = Bukkit.getPlayer(entry.getKey());
            sessions.remove(entry.getKey());
            if (p == null) {
                continue;
            }
            giveBack(p, persist(p, entry.getValue()).returned());
            p.closeInventory();
        }
    }

    /**
     * 把窗口内容写回打开时的那个背包。不允许放入的物品（含规则收紧前已存进去的潜影盒、大书）不写回，交给调用方还给玩家；
     * 来源背包不在原位或内容无法保存时，整窗内容都交还。
     */
    private Outcome persist(Player p, Session session) {
        Inventory inv = session.inventory();
        List<ItemStack> contents = new ArrayList<>();
        List<ItemStack> returned = new ArrayList<>();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (refusal(item) != null) {
                returned.add(item);
                contents.add(null);
            } else {
                contents.add(item);
            }
        }
        inv.clear();

        ItemStack bag = read(p, session.target());
        if (bag == null || !session.bagId().equals(BagStore.bagId(bag))) {
            plugin.getLogger().warning("背包窗口关闭时来源背包已不在原位：" + p.getName() + " " + session.bagId()
                    + "，内容退回玩家");
            returned.addAll(contents);
            return new Outcome(null, returned);
        }
        ItemStack updated;
        try {
            updated = BagStore.store(bag, contents);
        } catch (BagStore.BagDataException e) {
            plugin.getLogger().log(Level.WARNING, "背包内容无法保存，内容退回玩家：" + p.getName() + " " + session.bagId(), e);
            updated = BagStore.store(bag, List.of());
            returned.addAll(contents);
        }
        Tier tier = BagStore.tierOf(updated);
        if (tier != null) {
            updated.editMeta(meta -> meta.lore(null));
        }
        write(p, session.target(), updated);
        return new Outcome(updated, returned);
    }

    private static void giveBack(Player p, List<ItemStack> items) {
        for (ItemStack item : items) {
            if (item == null || item.getType().isAir()) {
                continue;
            }
            for (ItemStack left : p.getInventory().addItem(item).values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), left);
            }
        }
    }
}

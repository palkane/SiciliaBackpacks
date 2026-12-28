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
 * 背包窗口：打开时记下来源（玩家背包格、配饰背部槽或地面背包）和背包身份，窗口开着时锁住来源，
 * 关窗、死亡或插件停用时把窗口内容写回同一个背包。背包、潜影盒和 NBT 过大的书不能放进背包。
 * 内容存在物品上，所以来源背包一旦在窗口打开期间被移走就会刷物或丢物，来源格必须锁住。
 */
public final class BackpackGui implements Listener {
    public record Target(boolean accessory, int index, GroundBag ground) {
        public Target(boolean accessory, int index) {
            this(accessory, index, null);
        }

        static Target placed(GroundBag bag) {
            return new Target(false, -1, bag);
        }

        boolean reachable(Player p) {
            return ground == null || ground.reachable(p);
        }

        public static Target inventory(int slot) {
            return new Target(false, slot);
        }

        public static Target accessory(int slotId) {
            return new Target(true, slotId);
        }
    }

    record Session(Target target, String bagId, Inventory inventory, BagWindow<ItemStack> window, QuickMoves moves, UpgradePanel panel,
                   BackpackConfig config) {
    }

    /** 写回结果：写回后的背包（来源不在时为 null）与没能存进去、要还给玩家的物品。 */
    private record Outcome(ItemStack updated, List<ItemStack> returned) {
    }

    private final Plugin plugin;
    private final Map<UUID, Session> sessions = new HashMap<>();

    private final BundleScroll wheel;

    public BackpackGui(Plugin plugin) {
        this.plugin = plugin;
        wheel = new BundleScroll(plugin);
    }

    public record StorageSnapshot(int index, ItemStack[] contents) {}

    public StorageSnapshot storageSnapshot(Player p, Inventory top, int raw) {
        Session session = sessions.get(p.getUniqueId());
        if (session == null || session.inventory() != top || session.panel().active()
                || session.panel().station != null || p.getOpenInventory().getTopInventory() != top
                || !valid(p, session)) return null;
        var window = session.window();
        var contents = new ItemStack[window.contents.size()];
        for (int i = 0; i < contents.length; i++) {
            int visible = window.raw(i);
            ItemStack stack = visible < 0 ? window.contents.get(i) : top.getItem(visible);
            if (stack != null) contents[i] = stack.clone();
        }
        return new StorageSnapshot(window.index(raw), contents);
    }

    public boolean open(Player p, int invSlot) {
        return open(p, Target.inventory(invSlot));
    }

    boolean busy(Player player) {
        return sessions.containsKey(player.getUniqueId());
    }

    public boolean open(Player p, Target target) {
        return open(p, target, 0);
    }

    private boolean open(Player p, Target target, int row) {
        if (busy(p) || !target.reachable(p)) return true;
        ItemStack bag = read(p, target);
        Tier tier = BagStore.tierOf(bag);
        if (tier == null) {
            return false;
        }
        List<ItemStack> contents, modules;
        try {
            contents = BagStore.contents(bag, tier.capacity());
            modules = BagStore.modules(BagStore.moduleData(bag), tier);
        } catch (BagStore.BagDataException e) {
            plugin.getLogger().log(Level.WARNING, "背包内容损坏，拒绝打开：" + p.getName() + " " + BagStore.bagId(bag), e);
            p.sendMessage(Component.text("这个背包的数据无法读取，请联系管理员", NamedTextColor.RED));
            return true;
        }
        bag = BackpackColors.ensure(bag, tier);
        bag.editMeta(meta -> meta.lore(null));
        bag = BagStore.bindId(bag);
        if (!write(p, target, bag)) {
            p.sendMessage(Component.text("背包暂时无法打开", NamedTextColor.RED));
            return true;
        }

        var config = ((BackpacksPlugin) plugin).config();
        var window = new BagWindow<>(tier, contents);
        Inventory inv = Bukkit.createInventory(new BackpackHolder(), window.size(), title(tier, BackpackColors.read(bag), textured(config)));
        var moves = new QuickMoves(window, inv, p.getInventory(), target.accessory() ? -1 : target.index());
        window.restoreRow(row);
        Session session = new Session(target, BagStore.bagId(bag), inv, window, moves, new UpgradePanel(modules), config);
        header(session);
        render(session);
        try {
            if (window.scrollable()) wheel.begin(p, inv, step -> scroll(p, session, step));
            if (p.openInventory(inv) == null || p.getOpenInventory().getTopInventory() != inv) return true;
            sessions.put(p.getUniqueId(), session);
            if (window.scrollable()) wheel.opened(p);
        } finally {
            if (sessions.get(p.getUniqueId()) != session) wheel.end(p.getUniqueId());
        }
        if (target.ground() != null) {
            Bukkit.getScheduler().runTaskTimer(plugin, task -> {
                if (sessions.get(p.getUniqueId()) != session) {
                    task.cancel();
                } else if (!target.reachable(p) || !allowed(p, config)) {
                    p.closeInventory();
                    task.cancel();
                }
            }, 5L, 5L);
        }
        Bukkit.getPluginManager().callEvent(new BackpackOpenEvent(p, tier.id, target.accessory()));
        return true;
    }

    private static boolean textured(BackpackConfig config) {
        return config.texturedWindow()
                && Bukkit.getPluginManager().isPluginEnabled("CraftEngine");
    }

    static ItemStack marker(Material type, String label, boolean invisible) {
        ItemStack item = new ItemStack(type);
        item.editMeta(meta -> {
            meta.setMaxStackSize(1);
            if (invisible) meta.setItemModel(org.bukkit.NamespacedKey.minecraft("air"));
            if (label == null) meta.setHideTooltip(true);
            else meta.displayName(Component.text(label, NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
        });
        return item;
    }

    private void header(Session session) {
        var inv = session.inventory();
        var window = session.window();
        boolean skin = textured(session.config());
        for (int raw = 0; raw < BagWindow.FIRST; raw++) inv.setItem(raw, headerItem(session, raw, skin, window.scrollable()));
    }

    ItemStack headerItem(Session session, int raw, boolean skin, boolean scrollable) {
        if (raw < session.window().tier.upgradeSlots) {
            ItemStack icon = session.panel().icon(raw);
            return icon != null ? icon : marker(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "左键安装拓展", skin);
        }
        if (scrollable && BundleScroll.control(raw)) {
            String label = raw == BagWindow.UP ? "↑ 上一行" : "↓ 下一行";
            return marker(Material.PAPER, label + " · 左击换行", skin);
        }
        return marker(Material.GRAY_STAINED_GLASS_PANE, null, skin);
    }

    private static void render(Session session) {
        BagWindow<ItemStack> window = session.window();
        for (int raw = BagWindow.FIRST; raw < window.size(); raw++) {
            int index = window.index(raw);
            session.inventory().setItem(raw, index < 0 ? marker(Material.GRAY_STAINED_GLASS_PANE, null, false)
                    : window.contents.get(index));
        }
    }

    private void scroll(Player p, Session session, int step) {
        if (sessions.get(p.getUniqueId()) != session || p.getOpenInventory().getTopInventory() != session.inventory()) return;
        if (session.panel().active()) return;
        session.moves().reset();
        if (session.window().scroll(step, session.inventory()::getItem)) render(session);
    }

    /** Each background layer (tools/backpack_gui.py) is 176 wide and advances 177 = width + 1. */
    static final int LAYER_ADVANCE = 177;

    /**
     * 窗口标题：先画 CraftEngine 字体图做整窗底图（五层，主体/翻盖/织带三层按背包染色着色），再写档名。
     * 标题从 (8, 6) 开始，先左移 8 对齐窗口左边；最后一层画完后退回到 x = 8 写字。字色按翻盖明暗取深或浅。
     * 没有 CraftEngine 或配置关闭贴图时只写档名。
     */
    Component title(Tier tier, int[] colors, boolean textured) {
        if (!textured) {
            return Component.text("[背包] " + tier.name, NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false);
        }
        String image = "<image:siciliaitems:backpack_gui_r" + tier.id + "_";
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

    private static boolean allowed(Player player, BackpackConfig config) {
        return !RaidGuard.inRaid(player) && RaidGuard.worldAllowed(player, config.allowedWorlds());
    }

    private void panelClick(Player player, Session session, InventoryClickEvent event) {
        event.setCancelled(true);
        var panel = session.panel();
        if (!allowed(player, session.config()) || !session.bagId().equals(BagStore.bagId(read(player, session.target())))) return;
        if (panel.active()) {
            panel.click((BackpacksPlugin) plugin, player, session, event);
        } else {
            panel.slot(player, event, event.getRawSlot());
        }
        wheel.afterClick(player, event);
        if (panel.active()) showPanel(player, session);
        else {
            header(session);
            render(session);
        }
    }

    boolean valid(Player p, Session s) {
        return sessions.get(p.getUniqueId()) == s && p.isOnline() && !p.isDead() && allowed(p, s.config()) && s.target().reachable(p)
                && s.bagId().equals(BagStore.bagId(read(p, s.target())));
    }

    private static boolean free(Player p) {
        return switch (p.getOpenInventory().getType()) {
            case CRAFTING, CREATIVE -> true;
            default -> false;
        };
    }

    private void showPanel(Player p, Session s) {
        var panel = s.panel();
        int index = panel.selected();
        if (!Upgrade.of(panel.modules.get(index)).station()) {
            panel.draw(s);
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!valid(p, s) || panel.station != null || panel.selected() != index
                    || p.getOpenInventory().getTopInventory() != s.inventory()) return;
            try {
                var station = new Station(this, s, p, wheel);
                panel.station = station;
                wheel.end(p.getUniqueId());
                p.closeInventory();
                if (valid(p, s) && free(p)
                        && station.open((BackpacksPlugin) plugin)) return;
            } catch (RuntimeException | LinkageError ex) {
                plugin.getLogger().log(Level.SEVERE, "无法打开背包工作站：" + p.getName(), ex);
                p.sendMessage("工作站暂时无法打开");
            }
            panel.station = null;
            if (sessions.remove(p.getUniqueId(), s)) {
                if (p.getOpenInventory().getTopInventory() == s.inventory()) p.closeInventory();
                giveBack(p, persist(p, s).returned());
            }
        });
    }

    static ItemStack read(Player p, Target target) {
        if (target.ground() != null) return target.ground().read();
        if (!target.accessory()) {
            return target.index() < 0 ? null : p.getInventory().getItem(target.index());
        }
        return AccessoryBridge.equipped(p, target.index());
    }

    private boolean write(Player p, Target target, ItemStack bag) {
        if (target.ground() != null) {
            try {
                return target.ground().save(p, bag);
            } catch (RuntimeException ex) {
                plugin.getLogger().log(Level.SEVERE, "地面背包写回失败：" + BagStore.bagId(bag), ex);
                return false;
            }
        }
        if (!target.accessory()) {
            p.getInventory().setItem(target.index(), bag);
            return true;
        }
        if (!AccessoryBridge.equip(p, target.index(), bag)) return false;
        if (plugin instanceof BackpacksPlugin backpacks) {
            backpacks.backDisplay().refresh(p);
        }
        return true;
    }

    @EventHandler
    public void onReload(io.papermc.paper.event.server.ServerResourcesReloadedEvent event) {
        wheel.invalidateTags();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(e.getWhoClicked() instanceof Player p)) return;
        Session session = sessions.get(p.getUniqueId());
        if (session != null && session.panel().station != null && top == session.panel().station.inventory()) {
            session.panel().station.click(e);
            return;
        }
        if (!(top.getHolder() instanceof BackpackHolder)) return;
        int raw = e.getRawSlot();
        if (session == null || session.inventory() != top || !session.target().reachable(p)) {
            e.setCancelled(true);
            return;
        }
        if (session.panel().active() && Upgrade.of(session.panel().modules.get(session.panel().selected())).station()) {
            e.setCancelled(true);
            return;
        }
        if (session.panel().active() || (raw >= 0 && raw < session.window().tier.upgradeSlots)) {
            if (e.isCancelled() || touchesSource(e, session.target())) {
                e.setCancelled(true);
            } else {
                session.moves().reset();
                if (!session.panel().active()) session.window().capture(top::getItem);
                panelClick(p, session, e);
            }
            return;
        }
        wheel.afterClick(p, e);
        QuickMoves moves = session.moves();
        ItemStack previous = moves.consume(raw);
        if (e.isCancelled() || touchesSource(e, session.target())) {
            e.setCancelled(true);
            return;
        }
        if (raw >= 0 && raw < top.getSize() && session.window().index(raw) < 0) {
            if (e.getClick() == ClickType.LEFT && session.window().scrollable()
                    && BundleScroll.control(raw)) {
                Bukkit.getScheduler().runTask(plugin, () -> scroll(p, session, raw == BagWindow.UP ? -1 : 1));
            }
            e.setCancelled(true);
            return;
        }
        if (raw < 0) return;
        if (e.getClick() == ClickType.DOUBLE_CLICK) {
            ItemStack cursor = e.getCursor();
            e.setCancelled(true);
            if (QuickMoves.empty(e.getCurrentItem()) && !QuickMoves.empty(cursor)) {
                ItemStack result = moves.collect(cursor);
                if (result != cursor) p.setItemOnCursor(result);
            }
            return;
        }
        ItemStack incoming = movedIntoTop(e, p, top);
        String refusal = refusal(incoming, session.config());
        if (refusal == null && !Upgrade.accepts(session.panel().modules, incoming)) refusal = "过滤器未放行这件物品";
        if (refusal != null) {
            e.setCancelled(true);
            p.sendMessage(Component.text(refusal, NamedTextColor.RED));
            return;
        }
        if (e.getClick() != ClickType.SHIFT_LEFT && e.getClick() != ClickType.SHIFT_RIGHT) return;
        boolean intoBag = raw >= top.getSize();
        ItemStack item = e.getCurrentItem();
        if (QuickMoves.empty(item)) {
            if (previous != null && e.getClick() == ClickType.SHIFT_LEFT && QuickMoves.empty(e.getCursor())) {
                e.setCancelled(true);
                if (!intoBag || Upgrade.accepts(session.panel().modules, previous)) moves.moveMatching(previous, intoBag);
            }
            return;
        }
        if (e.getAction() != InventoryAction.MOVE_TO_OTHER_INVENTORY) return;
        if (e.getClick() == ClickType.SHIFT_LEFT && QuickMoves.empty(e.getCursor())) moves.remember(raw, item);
        if (intoBag && session.window().scrollable()) {
            e.setCancelled(true);
            moves.deposit(e.getSlot(), item);
        }
    }

    /** 不能放进背包的物品给出原因，可以放返回 null：背包、潜影盒、NBT 过大的书。 */
    static String refusal(ItemStack item, BackpackConfig config) {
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
                && item.serializeAsBytes().length > config.maxBookBytes()) {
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
        Session session = sessions.get(e.getWhoClicked().getUniqueId());
        if (session != null && session.panel().station != null && top == session.panel().station.inventory()) {
            session.panel().station.drag(e);
            return;
        }
        if (!(top.getHolder() instanceof BackpackHolder)) return;
        if (session == null || session.panel().active() || !(e.getWhoClicked() instanceof Player viewer)
                || !session.target().reachable(viewer)) {
            e.setCancelled(true);
            return;
        }
        if (!Upgrade.accepts(session.panel().modules, e.getOldCursor())
                && e.getRawSlots().stream().anyMatch(slot -> slot < top.getSize())) {
            e.setCancelled(true);
            return;
        }
        session.moves().reset();
        if (e.getWhoClicked() instanceof Player p) wheel.afterDrag(p);
        String refusal = refusal(e.getOldCursor(), session.config());
        for (int raw : e.getRawSlots()) {
            if (raw >= top.getSize()) continue;
            if (session.inventory() != top || session.window().index(raw) < 0) {
                e.setCancelled(true);
                return;
            }
            if (refusal != null) {
                e.setCancelled(true);
                e.getWhoClicked().sendMessage(Component.text(refusal, NamedTextColor.RED));
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getPlayer() instanceof Player p)) return;
        Session session = sessions.get(p.getUniqueId());
        if (session == null) return;
        var station = session.panel().station;
        if (e.getInventory() != (station == null ? session.inventory() : station.inventory())) return;
        sessions.remove(p.getUniqueId());
        giveBack(p, persist(p, session).returned());
        if (station != null && plugin.isEnabled()) {
            boolean manual = e.getReason() == InventoryCloseEvent.Reason.PLAYER;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!p.isOnline() || p.isDead() || busy(p) || !free(p)) return;
                p.updateInventory();
                if (!manual || !station.sameWorld() || !allowed(p, session.config()) || p.getGameMode() == org.bukkit.GameMode.SPECTATOR
                        || !QuickMoves.empty(p.getItemOnCursor())) return;
                if (session.bagId().equals(BagStore.bagId(read(p, session.target()))))
                    open(p, session.target(), session.window().row());
            });
        }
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
        if (updated == null || session.target().ground() != null) {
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
        wheel.close();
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
        wheel.end(p.getUniqueId());
        Inventory inv = session.inventory();
        if (session.panel().station != null) session.panel().station.finish();
        else if (!session.panel().active()) session.window().capture(inv::getItem);
        List<ItemStack> modules = session.panel().modules;
        List<ItemStack> contents = session.window().contents;
        List<ItemStack> returned = session.panel().returned;
        for (int i = 0; i < contents.size(); i++) {
            ItemStack item = contents.get(i);
            if (refusal(item, session.config()) != null) {
                returned.add(item);
                contents.set(i, null);
            }
        }
        ItemStack bag = read(p, session.target());
        if (bag == null || !session.bagId().equals(BagStore.bagId(bag))) {
            plugin.getLogger().warning("背包窗口关闭时来源背包已不在原位：" + p.getName() + " " + session.bagId()
                    + "，内容退回玩家");
            for (ItemStack item : contents) if (item != null) returned.add(item);
            for (ItemStack item : modules) if (item != null) returned.add(item);
            return new Outcome(null, returned);
        }
        ItemStack updated;
        try {
            UpgradeInventory.compactIfEnabled(modules, contents);
            updated = BagStore.withModules(BagStore.store(bag, contents), modules);
        } catch (BagStore.BagDataException e) {
            plugin.getLogger().log(Level.WARNING, "背包内容无法保存，内容退回玩家：" + p.getName() + " " + session.bagId(), e);
            updated = BagStore.withModules(BagStore.store(bag, List.of()), List.of());
            for (ItemStack item : contents) if (item != null) returned.add(item);
            for (ItemStack item : modules) if (item != null) returned.add(item);
        }
        Tier tier = BagStore.tierOf(updated);
        if (tier != null) {
            updated.editMeta(meta -> meta.lore(null));
        }
        if (!write(p, session.target(), updated)
                && (session.target().ground() != null || !updated.equals(read(p, session.target())))) {
            // A listener can throw after equip has already committed. Never refund the entire old bag a second time.
            var folder = plugin.getDataFolder().toPath().resolve("unconfirmed");
            try {
                java.nio.file.Files.createDirectories(folder);
                var file = folder.resolve(p.getUniqueId() + "-" + UUID.randomUUID() + ".nbt");
                java.nio.file.Files.write(file, updated.serializeAsBytes(), java.nio.file.StandardOpenOption.CREATE_NEW,
                        java.nio.file.StandardOpenOption.WRITE, java.nio.file.StandardOpenOption.SYNC);
                plugin.getLogger().severe("背包写回未确认，请核对原包 " + session.bagId() + " 与待核快照 " + file);
            } catch (java.io.IOException | RuntimeException failure) {
                plugin.getLogger().log(Level.SEVERE, "背包写回和快照失败：" + p.getUniqueId() + " " + session.bagId(), failure);
            }
            p.sendMessage(Component.text("背包保存异常，请联系管理员核对", NamedTextColor.RED));
            return new Outcome(null, returned);
        }
        inv.clear();
        return new Outcome(updated, returned);
    }

    static void giveBack(Player p, List<ItemStack> items) {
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

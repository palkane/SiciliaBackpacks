package dev.sicilia.backpacks;

import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;

/** Dyeing UI: pick a part, then a colour from the palette or type an RGB value in chat. */
public final class DyeMenu implements Listener {
    private static final int ZONE_COUNT = 3;
    private static final int[] ZONE_SLOTS = {10, 12, 14};
    private static final int RESET_ALL_SLOT = 16;

    private static final int[] BASIC = {
            0xF9FFFE, 0xF9801D, 0xC74EBD, 0x3AB3DA, 0xFED83D, 0x80C71F, 0xF38BAA, 0x474F52,
            0x9D9D97, 0x169C9C, 0x8932B8, 0x3C44AA, 0x835432, 0x5E7C16, 0xB02E26, 0x1D1D21};
    private static final String[] BASIC_NAMES = {
            "白", "橙", "品红", "淡蓝", "黄", "黄绿", "粉红", "灰",
            "淡灰", "青", "紫", "蓝", "棕", "绿", "红", "黑"};
    private static final int CUSTOM_SLOT = 45;
    private static final int BACK_SLOT = 49;
    private static final int RESET_ZONE_SLOT = 53;

    private static final Map<String, Integer> NAMED = new HashMap<>();

    static {
        NAMED.put("white", 0xF9FFFE);
        NAMED.put("orange", 0xF9801D);
        NAMED.put("magenta", 0xC74EBD);
        NAMED.put("light_blue", 0x3AB3DA);
        NAMED.put("yellow", 0xFED83D);
        NAMED.put("lime", 0x80C71F);
        NAMED.put("pink", 0xF38BAA);
        NAMED.put("gray", 0x474F52);
        NAMED.put("light_gray", 0x9D9D97);
        NAMED.put("cyan", 0x169C9C);
        NAMED.put("purple", 0x8932B8);
        NAMED.put("blue", 0x3C44AA);
        NAMED.put("brown", 0x835432);
        NAMED.put("green", 0x5E7C16);
        NAMED.put("red", 0xB02E26);
        NAMED.put("black", 0x1D1D21);
    }

    private final BackpacksPlugin plugin;

    public DyeMenu(BackpacksPlugin plugin) {
        this.plugin = plugin;
    }

    private static final class ZoneHolder implements InventoryHolder {
        final BackpackGui.Target target;
        Inventory inventory;

        ZoneHolder(BackpackGui.Target target) {
            this.target = target;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class PaletteHolder implements InventoryHolder {
        final BackpackGui.Target target;
        final int zone;
        Inventory inventory;

        PaletteHolder(BackpackGui.Target target, int zone) {
            this.target = target;
            this.zone = zone;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private record Pending(BackpackGui.Target target, int zone, long expires) {
    }

    private final Map<UUID, Pending> pending = new HashMap<>();

    public void open(Player p, int bagSlot) {
        open(p, BackpackGui.Target.inventory(bagSlot));
    }

    public void open(Player p, BackpackGui.Target target) {
        ItemStack bag = bag(p, target);
        Tier tier = BagStore.tierOf(bag);
        if (tier == null) {
            p.sendMessage(Component.text("手持一个背包才能染色", NamedTextColor.RED));
            return;
        }
        int[] colors = BackpackColors.read(bag);
        Component title = Component.text("[背包] 染色 · " + tier.name, NamedTextColor.GOLD)
                .decoration(TextDecoration.ITALIC, false);
        ZoneHolder holder = new ZoneHolder(target);
        Inventory inv = Bukkit.createInventory(holder, 27, title);
        holder.inventory = inv;
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, pane());
        }
        inv.setItem(ZONE_SLOTS[0], zoneIcon(Material.LEATHER_CHESTPLATE, "主体", colors[0]));
        inv.setItem(ZONE_SLOTS[1], zoneIcon(Material.LEATHER_HELMET, "翻盖", colors[1]));
        inv.setItem(ZONE_SLOTS[2], zoneIcon(Material.LEATHER_BOOTS, "织带与扣带", colors[2]));
        inv.setItem(RESET_ALL_SLOT, button(Material.BARRIER, "恢复默认配色",
                List.of(Component.text("三个部位恢复原始皮革色", NamedTextColor.GRAY))));
        p.openInventory(inv);
    }

    private void openPalette(Player p, BackpackGui.Target target, int zone) {
        ItemStack bag = bag(p, target);
        Tier tier = BagStore.tierOf(bag);
        if (tier == null) {
            p.closeInventory();
            p.sendMessage(Component.text("背包不在手上，染色已取消", NamedTextColor.RED));
            return;
        }
        int current = BackpackColors.read(bag)[zone];
        Component title = Component.text("[背包] 染色 · " + BackpackColors.ZONE_NAMES[zone]
                + " · " + BackpackColors.hex(current), NamedTextColor.GOLD)
                .decoration(TextDecoration.ITALIC, false);
        PaletteHolder holder = new PaletteHolder(target, zone);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.inventory = inv;
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, pane());
        }
        for (int i = 0; i < BASIC.length; i++) {
            inv.setItem(i, swatch(BASIC_NAMES[i], BASIC[i]));
        }
        int slot = 18;
        for (int hue = 0; hue < 360 && slot < 45; hue += 13) {
            int rgb = hsv(hue / 360f, 0.62f, 0.95f);
            inv.setItem(slot++, swatch(BackpackColors.hex(rgb), rgb));
        }
        inv.setItem(CUSTOM_SLOT, button(Material.PAPER, "输入自定义颜色",
                List.of(Component.text("点击后在聊天栏输入 #RRGGBB", NamedTextColor.GRAY),
                        Component.text("也可输入 255,128,0 或颜色名", NamedTextColor.DARK_GRAY))));
        inv.setItem(BACK_SLOT, button(Material.ARROW, "返回", List.of()));
        inv.setItem(RESET_ZONE_SLOT, button(Material.BARRIER, "本部位恢复默认",
                List.of(Component.text(BackpackColors.hex(BackpackColors.DEFAULT[zone]), NamedTextColor.GRAY))));
        p.openInventory(inv);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) {
            return;
        }
        Inventory top = e.getView().getTopInventory();
        int raw = e.getRawSlot();
        if (top.getHolder() instanceof ZoneHolder holder) {
            e.setCancelled(true);
            if (raw >= top.getSize()) {
                return;
            }
            for (int zone = 0; zone < ZONE_COUNT; zone++) {
                if (raw == ZONE_SLOTS[zone]) {
                    openPalette(p, holder.target, zone);
                    return;
                }
            }
            if (raw == RESET_ALL_SLOT) {
                ItemStack bag = bag(p, holder.target);
                Tier tier = BagStore.tierOf(bag);
                if (tier == null) {
                    p.closeInventory();
                    p.sendMessage(Component.text("背包不在手上，染色已取消", NamedTextColor.RED));
                    return;
                }
                ItemStack painted = BackpackColors.paint(bag, tier, BackpackColors.DEFAULT);
                LoreBuilder.apply(painted, tier);
                write(p, holder.target, painted);
                open(p, holder.target);
                p.sendMessage(Component.text("已恢复原始配色", NamedTextColor.GREEN));
            }
            return;
        }
        if (top.getHolder() instanceof PaletteHolder holder) {
            e.setCancelled(true);
            if (raw >= top.getSize()) {
                return;
            }
            if (raw < BASIC.length) {
                apply(p, holder.target, holder.zone, BASIC[raw]);
                return;
            }
            if (raw >= 18 && raw < 45) {
                int hue = (raw - 18) * 13;
                apply(p, holder.target, holder.zone, hsv((hue % 360) / 360f, 0.62f, 0.95f));
                return;
            }
            if (raw == CUSTOM_SLOT) {
                pending.put(p.getUniqueId(), new Pending(holder.target, holder.zone,
                        System.currentTimeMillis() + 60_000L));
                p.closeInventory();
                p.sendMessage(Component.text("在聊天栏输入颜色：", NamedTextColor.YELLOW)
                        .append(Component.text("#RRGGBB", NamedTextColor.WHITE))
                        .append(Component.text("，输入 cancel 取消", NamedTextColor.GRAY)));
                return;
            }
            if (raw == BACK_SLOT) {
                open(p, holder.target);
                return;
            }
            if (raw == RESET_ZONE_SLOT) {
                apply(p, holder.target, holder.zone, BackpackColors.DEFAULT[holder.zone]);
            }
        }
    }

    private void apply(Player p, BackpackGui.Target target, int zone, int rgb) {
        ItemStack bag = bag(p, target);
        Tier tier = BagStore.tierOf(bag);
        if (tier == null) {
            p.closeInventory();
            p.sendMessage(Component.text("背包不在手上，染色已取消", NamedTextColor.RED));
            return;
        }
        int[] colors = BackpackColors.read(bag);
        colors[zone] = rgb & 0xFFFFFF;
        ItemStack painted = BackpackColors.paint(bag, tier, colors);
        LoreBuilder.apply(painted, tier);
        write(p, target, painted);
        p.sendActionBar(Component.text(BackpackColors.ZONE_NAMES[zone] + " → "
                + BackpackColors.hex(rgb), NamedTextColor.AQUA));
    }


    private ItemStack bag(Player p, BackpackGui.Target target) {
        if (!target.accessory()) return p.getInventory().getItem(target.index());
        return AccessoryBridge.equipped(p, target.index());
    }

    private void write(Player p, BackpackGui.Target target, ItemStack item) {
        if (!target.accessory()) {
            p.getInventory().setItem(target.index(), item);
            return;
        }
        AccessoryBridge.equip(p, target.index(), item);
        plugin.backDisplay().refresh(p);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        Pending task = pending.get(id);
        if (task == null) {
            return;
        }
        pending.remove(id);
        String text = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();
        e.setCancelled(true);
        if (text.equalsIgnoreCase("cancel") || text.equalsIgnoreCase("取消")) {
            e.getPlayer().sendMessage(Component.text("已取消染色", NamedTextColor.GRAY));
            return;
        }
        Integer rgb = parse(text);
        if (rgb == null) {
            e.getPlayer().sendMessage(Component.text("颜色格式不正确，示例：#4A90D9 或 74,144,217", NamedTextColor.RED));
            return;
        }
        if (System.currentTimeMillis() > task.expires()) {
            e.getPlayer().sendMessage(Component.text("输入超时，请重新打开染色界面", NamedTextColor.RED));
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            apply(e.getPlayer(), task.target(), task.zone(), rgb);
            openPalette(e.getPlayer(), task.target(), task.zone());
        });
    }

    /** LOW：先于配饰栏的潜行右键快捷装备认领这个手势，配饰栏看到 useItemInHand=DENY 就不再处理。 */
    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !e.getPlayer().isSneaking()) {
            return;
        }
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        ItemStack item = e.getItem();
        if (BagStore.tier(item) == 0) {
            return;
        }
        Player p = e.getPlayer();
        e.setCancelled(true);
        if (!RaidGuard.worldAllowed(p, plugin.allowedWorlds())) {
            p.sendMessage(Component.text("背包只能在主世界使用", NamedTextColor.RED));
            return;
        }
        if (RaidGuard.inRaid(p)) {
            p.sendMessage(Component.text("副本里不能整理随身背包", NamedTextColor.RED));
            return;
        }
        open(p, p.getInventory().getHeldItemSlot());
    }

    static Integer parse(String text) {
        String s = text.trim();
        if (s.startsWith("#")) {
            s = s.substring(1);
        }
        Integer named = NAMED.get(s.toLowerCase().replace(' ', '_'));
        if (named != null) {
            return named;
        }
        if (s.contains(",")) {
            String[] parts = s.split(",");
            if (parts.length != 3) {
                return null;
            }
            int[] v = new int[3];
            for (int i = 0; i < 3; i++) {
                try {
                    v[i] = Integer.parseInt(parts[i].trim());
                } catch (NumberFormatException ex) {
                    return null;
                }
                if (v[i] < 0 || v[i] > 255) {
                    return null;
                }
            }
            return (v[0] << 16) | (v[1] << 8) | v[2];
        }
        if (s.length() == 6) {
            try {
                return Integer.parseInt(s, 16);
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        return null;
    }

    private static int hsv(float h, float s, float v) {
        int i = (int) (h * 6) % 6;
        float f = h * 6 - (float) Math.floor(h * 6);
        int p = (int) (255 * v * (1 - s));
        int q = (int) (255 * v * (1 - f * s));
        int t = (int) (255 * v * (1 - (1 - f) * s));
        int vv = (int) (255 * v);
        return switch (i) {
            case 0 -> (vv << 16) | (t << 8) | p;
            case 1 -> (q << 16) | (vv << 8) | p;
            case 2 -> (p << 16) | (vv << 8) | t;
            case 3 -> (p << 16) | (q << 8) | vv;
            case 4 -> (t << 16) | (p << 8) | vv;
            default -> (vv << 16) | (p << 8) | q;
        };
    }

    private static ItemStack zoneIcon(Material material, String name, int rgb) {
        ItemStack item = new ItemStack(material);
        ItemMeta raw = item.getItemMeta();
        if (raw instanceof LeatherArmorMeta meta) {
            meta.setColor(Color.fromRGB(rgb));
            item.setItemMeta(meta);
        }
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name, NamedTextColor.GOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                line("当前 " + BackpackColors.hex(rgb), NamedTextColor.WHITE),
                line("点击选择颜色", NamedTextColor.GRAY)));
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack swatch(String name, int rgb) {
        ItemStack item = new ItemStack(Material.LEATHER_BOOTS);
        ItemMeta raw = item.getItemMeta();
        if (raw instanceof LeatherArmorMeta meta) {
            meta.setColor(Color.fromRGB(rgb));
            item.setItemMeta(meta);
        }
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name + " " + BackpackColors.hex(rgb), NamedTextColor.WHITE)
                .decoration(TextDecoration.ITALIC, false));
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack button(Material material, String name, List<Component> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name, NamedTextColor.YELLOW)
                .decoration(TextDecoration.ITALIC, false));
        List<Component> out = new ArrayList<>();
        for (Component c : lore) {
            out.add(c.decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(out);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack pane() {
        ItemStack item = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(" "));
        item.setItemMeta(meta);
        return item;
    }

    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }
}

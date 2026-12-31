package dev.sicilia.backpacks;

import java.util.List;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import static dev.sicilia.backpacks.QuickMoves.empty;
import static dev.sicilia.backpacks.Upgrade.*;

final class UpgradePanel {
    final List<ItemStack> modules;
    final List<ItemStack> returned = new java.util.ArrayList<>();
    Station station;
    private int selected = -1;
    private int page;

    UpgradePanel(List<ItemStack> modules) {
        this.modules = modules;
    }

    private void select(int index) {
        selected = index;
        page = 0;
    }

    int selected() {
        return selected;
    }

    boolean active() {
        return selected >= 0;
    }

    private static Component text(String value) {
        return Component.text(value, NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false);
    }

    ItemStack icon(int index) {
        var module = modules.get(index);
        if (empty(module)) return null;
        var display = module.clone();
        display.editMeta(meta -> meta.lore(List.of(text("左键取出 · 右键打开"))));
        return display;
    }

    void slot(Player p, InventoryClickEvent e, int raw) {
        var cursor = e.getCursor();
        var current = modules.get(raw);
        if (e.getClick() == ClickType.RIGHT && !empty(current) && empty(cursor)) {
            select(raw);
        } else if (e.getClick() == ClickType.LEFT) {
            if (empty(cursor) && !empty(current)) {
                modules.set(raw, null);
                p.setItemOnCursor(current);
            } else if (empty(current) && !empty(cursor)) {
                Upgrade type = of(cursor);
                if (type == null || cursor.getAmount() != 1 || cursor.getMaxStackSize() != 1) {
                    p.sendMessage("这里只能安装背包拓展");
                } else if (modules.stream().anyMatch(item -> of(item) == type)) {
                    p.sendMessage("已经装有这种拓展");
                } else {
                    modules.set(raw, cursor.clone());
                    p.setItemOnCursor(null);
                }
            }
        }
    }

    private static void button(Inventory inv, int raw, Material material, String label, String... lore) {
        ItemStack item = ItemStack.of(material);
        item.editMeta(meta -> {
            meta.displayName(text(label));
            meta.lore(Stream.of(lore).map(UpgradePanel::text).toList());
        });
        inv.setItem(raw, item);
    }

    private static boolean samples(Upgrade type) {
        return switch (type) {
            case FILTER, VOID, PICKUP, MAGNET, FEED, REFILL, DEPOSIT, RESTOCK -> true;
            default -> false;
        };
    }

    private static String toggleLabel(Upgrade type, ItemStack module) {
        return type.enabled(module) ? "已开启 · 点击暂停" : "已暂停 · 点击开启";
    }

    void draw(BackpackGui.Session s) {
        var inv = s.inventory();
        var config = s.config();
        var m = modules.get(selected);
        var type = of(m);
        inv.clear();
        button(inv, 0, Material.ARROW, "返回背包");
        var title = icon(selected);
        title.editMeta(meta -> meta.lore(List.of(text(type.hint))));
        inv.setItem(4, title);
        if (samples(type)) {
            boolean only = type == VOID || type == DEPOSIT || type == RESTOCK;
            for (int i = 0; i < 9; i++) {
                String id = sample(m, i);
                Material mat = id.startsWith("minecraft:") ? Material.matchMaterial(id) : null;
                if (id.isEmpty()) button(inv, 18 + i, Material.LIGHT_GRAY_STAINED_GLASS_PANE,
                        "空样本", "点击下方物品栏选择，不消耗物品");
                else button(inv, 18 + i, mat == null ? Material.NAME_TAG : mat, id, "点击清除样本");
            }
            if (!only) {
                boolean white = get(m, "allow") == 1;
                button(inv, 11, Material.HOPPER, white ? "白名单 · 点击切换为黑名单" : "黑名单 · 点击切换为白名单",
                        white ? "只对样本生效" : type == FEED ? "吃样本以外的食物，金苹果除外" : "对样本以外的物品生效");
            } else button(inv, 11, Material.HOPPER, "只处理样本", type == VOID ? "只销毁无特殊数据的普通物品" : "未设置样本时不工作");
        }
        switch (type) {
            case SLEEP -> button(inv, 13, Material.RED_BED, type.hint);
            case XP -> {
                button(inv, 13, Material.EXPERIENCE_BOTTLE, "已存 " + get(m, "xp") + " 点");
                button(inv, 11, Material.LIME_DYE, "存入 " + config.xpStep() + " 点", "右键存入全部");
                button(inv, 15, Material.ORANGE_DYE, "取出 " + config.xpStep() + " 点", "右键取出全部");
            }
            case TANK -> {
                button(inv, 11, Material.WATER_BUCKET, "存入一桶水");
                button(inv, 13, Material.LAVA_BUCKET, "存入一桶岩浆");
                int n = get(m, "fluid");
                button(inv, 15, Material.BUCKET, "取出一桶", (n < 0 ? "岩浆 " : "水 ") + Math.abs(n) + " / " + config.tankBuckets() + " 桶");
            }
            case MUSIC -> {
                var discs = UpgradeInventory.discs(s.window().contents);
                page = Math.min(page, Math.max(0, (discs.size() - 1) / 9));
                for (int i = 0; i < 9 && page * 9 + i < discs.size(); i++) inv.setItem(18 + i, discs.get(page * 9 + i).clone());
                button(inv, 13, Material.BARRIER, "停止播放", discs.isEmpty() ? "请先把唱片放进包里" : "点击下方唱片播放");
                if (page > 0) button(inv, 11, Material.ARROW, "上一页");
                if (discs.size() > page * 9 + 9) button(inv, 15, Material.ARROW, "下一页");
            }
            default -> {
                button(inv, 13, type.enabled(m) ? Material.LIME_DYE : Material.GRAY_DYE, toggleLabel(type, m), type.hint);
                if (type == COMPACT) button(inv, 15, Material.IRON_BLOCK, "立即压缩");
                if (type == MAGNET) button(inv, 15, Material.COMPASS, "范围：" + (config.magnetRadius() + get(m, "radius")) + " 格 · 点击调整");
                if (type == FEED) button(inv, 15, Material.BREAD, "饥饿值不高于 " + (config.feedLevel() + get(m, "food")) + " 时进食 · 点击调整");
                if (type == RESTOCK) button(inv, 15, Material.CHEST, "每种样本补到一组");
            }
        }
    }

    void click(BackpacksPlugin plugin, Player p, BackpackGui.Session s, InventoryClickEvent e) {
        if (e.getClick() != ClickType.LEFT && e.getClick() != ClickType.RIGHT) return;
        int raw = e.getRawSlot();
        if (raw < 0) return;
        if (raw == 0) {
            selected = -1;
            return;
        }
        var m = modules.get(selected);
        var type = of(m);
        var contents = s.window().contents;
        if (samples(type)) {
            if (raw >= s.inventory().getSize()) {
                var item = e.getCurrentItem();
                if (empty(item) || BackpackGui.refusal(item, s.config()) != null || matches(m, item)) return;
                if (type == VOID && !plain(item)) {
                    p.sendMessage("这里只接受普通物品作为样本");
                    return;
                }
                for (int i = 0; i < 9; i++) if (sample(m, i).isEmpty()) {
                    sample(m, i, identity(item));
                    break;
                }
                return;
            }
            if (raw >= 18 && raw < 27) sample(m, raw - 18, "");
            if (raw == 11 && type != VOID && type != DEPOSIT && type != RESTOCK)
                put(m, "allow", 1 - get(m, "allow"));
        }
        switch (type) {
            case SLEEP -> {
                if (raw == 13) plugin.effects().sleep(p, s);
            }
            case XP -> {
                if (raw == 11 || raw == 15) UpgradeInventory.experience(p, m, raw == 11, e.isRightClick(),
                        s.config().xpStep(), s.config().xpCapacity());
            }
            case TANK -> {
                if (raw == 11 || raw == 13 || raw == 15) UpgradeInventory.bucket(p, m, contents, raw, s.config().tankBuckets());
            }
            case MUSIC -> {
                var discs = UpgradeInventory.discs(contents);
                if (raw == 11 && page > 0) page--;
                else if (raw == 15 && discs.size() > page * 9 + 9) page++;
                else if (raw == 13) plugin.effects().play(p, null);
                else if (raw >= 18 && raw < 27 && page * 9 + raw - 18 < discs.size())
                    plugin.effects().play(p, discs.get(page * 9 + raw - 18));
            }
            default -> {
                if (raw == 13) put(m, "switch", type.enabled(m) ? 2 : 1);
                if (raw == 15 && type == MAGNET) put(m, "radius", (get(m, "radius") + 1) % 6);
                if (raw == 15 && type == FEED) put(m, "food", (get(m, "food") + 2) % 10);
                if (raw == 15 && type == COMPACT) UpgradeInventory.compact(contents);
            }
        }
    }
}

package dev.sicilia.backpacks;

import de.tr7zw.nbtapi.NBT;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import static dev.sicilia.backpacks.QuickMoves.empty;

enum Upgrade {
    PICKUP("自动拾取", "捡起的物品优先收入背包"),
    MAGNET("磁铁", "牵引视线内的掉落物"),
    FILTER("过滤器", "限制放入背包的物品，取出不受限"),
    FEED("自动进食", "饥饿时按顺序取用包里的食物，包括作物和料理"),
    REFILL("自动补充", "用尽方块或食物时补回原位"),
    COMPACT("自动压缩", "九份金属、宝石或煤等压成一块"),
    VOID("虚空", "销毁指定的普通掉落物，不清理存货"),
    CRAFT("工作台", "展开随身工作台"),
    FURNACE("熔炉", "展开随身熔炉"),
    BLAST("高炉", "展开随身高炉"),
    SMOKE("烟熏炉", "展开随身烟熏炉"),
    CUTTER("切石机", "展开随身切石机"),
    ANVIL("铁砧", "展开随身铁砧"),
    ENDER("末影箱", "展开自己的末影箱"),
    XP("经验储存", "按经验点存取"),
    TANK("储液罐", "用包里的桶存取水和岩浆"),
    DEPOSIT("自动存入", "打开普通箱子或木桶时存入指定物品"),
    RESTOCK("自动补货", "打开普通箱子或木桶时补足指定物品"),
    MUSIC("唱片机", "播放包内的唱片"),
    SLEEP("睡袋", "夜间就地休息，不改变重生点");

    final String title, hint;
    private static final Map<String, Upgrade> TYPES = new HashMap<>();
    static {
        for (Upgrade u : values()) TYPES.put(u.id(), u);
    }

    Upgrade(String title, String hint) {
        this.title = title;
        this.hint = hint;
    }

    String id() {
        return "siciliaitems:backpack_module_" + name().toLowerCase(Locale.ROOT);
    }

    static String ce(ItemStack item) {
        if (empty(item) || !item.hasItemMeta()) return "";
        String key = NBT.get(item, n -> n.hasTag(BackpackColors.CE_ID) ? n.getString(BackpackColors.CE_ID) : "");
        return key == null ? "" : key;
    }

    static Upgrade of(ItemStack item) {
        return TYPES.get(ce(item));
    }

    static NamespacedKey key(String name) {
        return new NamespacedKey("siciliabackpacks", name);
    }

    static int get(ItemStack item, String key) {
        return item.getPersistentDataContainer().getOrDefault(key(key), PersistentDataType.INTEGER, 0);
    }

    static void put(ItemStack item, String name, int value) {
        item.editPersistentDataContainer(p -> p.set(key(name), PersistentDataType.INTEGER, value));
    }

    static String sample(ItemStack item, int index) {
        return item.getPersistentDataContainer().getOrDefault(key("sample_" + index), PersistentDataType.STRING, "");
    }

    static String identity(ItemStack item) {
        String ce = ce(item);
        return ce.isEmpty() ? item.getType().getKey().toString() : ce;
    }

    static void sample(ItemStack item, int index, String id) {
        item.editPersistentDataContainer(p -> {
            var key = key("sample_" + index);
            if (id.isEmpty()) p.remove(key);
            else p.set(key, PersistentDataType.STRING, id);
        });
    }

    static boolean matches(ItemStack module, ItemStack item) {
        String id = identity(item);
        for (int i = 0; i < 9; i++) if (sample(module, i).equals(id)) return true;
        return false;
    }

    boolean enabled(ItemStack module) {
        return get(module, "switch") == 0 ? switch (this) {
            case VOID, DEPOSIT, RESTOCK, FURNACE, SMOKE, BLAST -> false;
            default -> true;
        } : get(module, "switch") == 1;
    }

    boolean station() {
        return furnace() || this == CRAFT || this == CUTTER || this == ANVIL || this == ENDER;
    }

    boolean furnace() {
        return this == FURNACE || this == SMOKE || this == BLAST;
    }

    static boolean plain(ItemStack item) {
        return !empty(item) && !item.hasItemMeta() && item.isSimilar(ItemStack.of(item.getType()));
    }

    static boolean accepts(List<ItemStack> modules, ItemStack item) {
        if (empty(item)) return true;
        for (ItemStack module : modules) {
            if (of(module) == FILTER && FILTER.enabled(module)) {
                return matches(module, item) == (get(module, "allow") == 1);
            }
        }
        return true;
    }

    static void validate(List<ItemStack> modules) {
        var types = java.util.EnumSet.noneOf(Upgrade.class);
        for (ItemStack module : modules) {
            if (empty(module)) continue;
            Upgrade type = of(module);
            if (type == null || !types.add(type) || module.getAmount() != 1 || module.getMaxStackSize() != 1)
                throw new BagStore.BagDataException("拓展槽数据异常", null);
        }
    }
}

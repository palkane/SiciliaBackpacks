package dev.sicilia.backpacks;

import java.lang.reflect.Method;
import java.util.function.Predicate;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * 对配饰栏（SiciliaAccessories）的反射桥：没装配饰栏时背包的所有功能照常，
 * 只是不能放进背部槽。走反射是为了不让配饰栏成为硬依赖。
 */
final class AccessoryBridge {

    private static final boolean PRESENT;
    private static Method equipped;
    private static Method equippedAt;
    private static Method indexOf;
    private static Method equip;
    private static Method registerCategory;

    static {
        boolean present = false;
        try {
            Class<?> api = Class.forName("dev.sicilia.accessories.AccessoriesApi");
            equipped = api.getMethod("equipped", Player.class, String.class);
            equippedAt = api.getMethod("equipped", Player.class, String.class, int.class);
            indexOf = api.getMethod("equippedIndex", Player.class, String.class);
            equip = api.getMethod("equip", Player.class, String.class, int.class, ItemStack.class);
            registerCategory = api.getMethod("registerCategory", String.class, Predicate.class);
            Method available = api.getMethod("available");
            present = (boolean) available.invoke(null);
        } catch (ReflectiveOperationException | LinkageError error) {
            present = false;
        }
        PRESENT = present;
    }

    private AccessoryBridge() {}

    static boolean available() {
        return PRESENT;
    }

    /** 让背包物品被配饰栏认作背部配饰。 */
    static void registerBackpackCategory() {
        if (!PRESENT) return;
        try {
            registerCategory.invoke(null, BackpacksPlugin.ACCESSORY_SLOT,
                    (Predicate<ItemStack>) item -> BagStore.tier(item) > 0);
        } catch (ReflectiveOperationException | RuntimeException error) {
            Bukkit.getLogger().warning("[SiciliaBackpacks] 无法向配饰栏注册背部类别：" + error);
        }
    }

    static ItemStack equipped(Player player) {
        return equipped(player, -1);
    }

    /** index < 0 表示第一件已装备的背包。 */
    static ItemStack equipped(Player player, int index) {
        if (!PRESENT || player == null) return null;
        try {
            Object item = index < 0
                    ? equipped.invoke(null, player, BackpacksPlugin.ACCESSORY_SLOT)
                    : equippedAt.invoke(null, player, BackpacksPlugin.ACCESSORY_SLOT, index);
            return item == null ? null : (ItemStack) item;
        } catch (ReflectiveOperationException | RuntimeException error) {
            return null;
        }
    }

    static int index(Player player) {
        if (!PRESENT || player == null) return -1;
        try {
            return (int) indexOf.invoke(null, player, BackpacksPlugin.ACCESSORY_SLOT);
        } catch (ReflectiveOperationException | RuntimeException error) {
            return -1;
        }
    }

    static boolean equip(Player player, int index, ItemStack item) {
        if (!PRESENT || player == null) return false;
        try {
            return (boolean) equip.invoke(null, player, BackpacksPlugin.ACCESSORY_SLOT, index, item);
        } catch (ReflectiveOperationException | RuntimeException error) {
            return false;
        }
    }
}

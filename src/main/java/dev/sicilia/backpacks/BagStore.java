package dev.sicilia.backpacks;

import de.tr7zw.nbtapi.NBT;
import de.tr7zw.nbtapi.iface.ReadWriteItemNBT;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;

/** All item-level state: tier, id and serialized contents live in the item's custom data. */
public final class BagStore {
    public static final String T_TIER = "sicilia_backpack_tier";
    public static final String T_ID = "sicilia_backpack_id";
    public static final String T_ITEMS = "sicilia_backpack_items";

    /** 背包内容读写失败；调用方必须拒绝打开或退回物品，不能当成空包继续。 */
    public static final class BagDataException extends RuntimeException {
        BagDataException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private BagStore() {
    }

    public static int tier(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return 0;
        }
        Integer t = NBT.get(item, n -> n.hasTag(T_TIER) ? n.getInteger(T_TIER) : 0);
        return t == null ? 0 : t;
    }

    public static Tier tierOf(ItemStack item) {
        int t = tier(item);
        if (t < 1 || t > 6) {
            return null;
        }
        return Tier.of(t);
    }

    public static String bagId(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return "";
        }
        String id = NBT.get(item, n -> n.hasTag(T_ID) ? n.getString(T_ID) : "");
        return id == null ? "" : id;
    }

    public static ItemStack bindId(ItemStack item) {
        String id = bagId(item);
        if (item == null || item.getType().isAir() || !id.isEmpty()) {
            return item;
        }
        ItemStack out = item.clone();
        NBT.modify(out, (Consumer<ReadWriteItemNBT>) n -> n.setString(T_ID, UUID.randomUUID().toString()));
        return out;
    }

    private static ItemStack[] read(byte[] data) {
        if (data == null || data.length == 0) {
            return new ItemStack[0];
        }
        try (BukkitObjectInputStream in = new BukkitObjectInputStream(new ByteArrayInputStream(data))) {
            int n = in.readInt();
            if (n < 0 || n > 120) throw new IOException("背包格数异常");
            ItemStack[] out = new ItemStack[n];
            for (int i = 0; i < n; i++) {
                if (in.readBoolean()) {
                    int length = in.readInt();
                    if (length <= 0 || length > data.length) throw new IOException("物品长度异常");
                    byte[] buf = new byte[length];
                    in.readFully(buf);
                    out[i] = ItemStack.deserializeBytes(buf);
                }
            }
            return out;
        } catch (IOException | RuntimeException e) {
            throw new BagDataException("背包内容无法读取", e);
        }
    }

    private static byte[] write(List<ItemStack> items) {
        try (ByteArrayOutputStream bos = new ByteArrayOutputStream();
             BukkitObjectOutputStream out = new BukkitObjectOutputStream(bos)) {
            out.writeInt(items.size());
            for (ItemStack item : items) {
                if (item == null || item.getType().isAir()) {
                    out.writeBoolean(false);
                } else {
                    out.writeBoolean(true);
                    byte[] blob = item.serializeAsBytes();
                    out.writeInt(blob.length);
                    out.write(blob);
                }
            }
            out.flush();
            return bos.toByteArray();
        } catch (IOException | RuntimeException e) {
            throw new BagDataException("背包内容无法保存", e);
        }
    }

    /** 按容量展开的内容；数据损坏时抛 {@link BagDataException}。 */
    public static List<ItemStack> contents(ItemStack bag, int capacity) {
        ItemStack[] items = read(rawContents(bag));
        for (int i = capacity; i < items.length; i++) {
            if (items[i] != null && !items[i].getType().isAir()) {
                throw new BagDataException("背包中有超出当前容量的物品", null);
            }
        }
        List<ItemStack> out = new ArrayList<>(capacity);
        for (int i = 0; i < capacity; i++) {
            out.add(i < items.length && items[i] != null ? items[i] : null);
        }
        return out;
    }

    /** 已存物品的格数上界（最后一个非空格 + 1）；数据损坏时抛 {@link BagDataException}。 */
    public static int usedLength(ItemStack bag) {
        ItemStack[] items = read(rawContents(bag));
        for (int i = items.length - 1; i >= 0; i--) {
            if (items[i] != null && !items[i].getType().isAir()) {
                return i + 1;
            }
        }
        return 0;
    }

    private static final String MODULES = "sicilia_backpack_modules";

    static byte[] moduleData(ItemStack bag) {
        return NBT.get(bag, n -> n.hasTag(MODULES) ? n.getByteArray(MODULES) : new byte[0]);
    }

    static List<ItemStack> modules(byte[] data, Tier tier) {
        ItemStack[] items = read(data);
        if (items.length > tier.upgradeSlots) throw new BagDataException("拓展超过槽位上限", null);
        var result = new ArrayList<>(java.util.Arrays.asList(items));
        while (result.size() < tier.upgradeSlots) result.add(null);
        Upgrade.validate(result);
        return result;
    }

    static ItemStack withModules(ItemStack bag, List<ItemStack> modules) {
        Upgrade.validate(modules);
        byte[] data = modules.stream().allMatch(QuickMoves::empty) ? null : write(modules);
        var out = bag.clone();
        NBT.modify(out, (Consumer<ReadWriteItemNBT>) n -> {
            if (data == null) n.removeKey(MODULES);
            else n.setByteArray(MODULES, data);
        });
        return out;
    }

    private static byte[] rawContents(ItemStack bag) {
        if (bag == null || bag.getType().isAir()) {
            return new byte[0];
        }
        byte[] data = NBT.get(bag, n -> n.hasTag(T_ITEMS) ? n.getByteArray(T_ITEMS) : new byte[0]);
        return data == null ? new byte[0] : data;
    }

    /** 写回内容并返回新物品；序列化失败时抛 {@link BagDataException}，原物品不变。 */
    public static ItemStack store(ItemStack bag, List<ItemStack> contents) {
        boolean empty = contents.stream().allMatch(i -> i == null || i.getType().isAir());
        byte[] data = empty ? null : write(contents);
        ItemStack out = bag.clone();
        NBT.modify(out, (Consumer<ReadWriteItemNBT>) n -> {
            if (data == null) {
                n.removeKey(T_ITEMS);
            } else {
                n.setByteArray(T_ITEMS, data);
            }
        });
        return out;
    }

    /** 把旧背包的身份、内容、拓展和染色带到升级后的新背包上。 */
    public static ItemStack carryOver(ItemStack from, ItemStack to) {
        byte[] data = rawContents(from);
        byte[] modules = moduleData(from);
        String id = bagId(from);
        int[] colors = NBT.get(from, n -> n.hasTag(BackpackColors.T_COLORS) ? n.getIntArray(BackpackColors.T_COLORS) : null);
        ItemStack out = to.clone();
        NBT.modify(out, (Consumer<ReadWriteItemNBT>) n -> {
            if (data.length > 0) {
                n.setByteArray(T_ITEMS, data);
            }
            if (modules.length > 0) n.setByteArray(MODULES, modules);
            if (!id.isEmpty()) {
                n.setString(T_ID, id);
            }
            if (colors != null) {
                n.setIntArray(BackpackColors.T_COLORS, colors);
            }
        });
        return out;
    }

    /** 只用于外观显示的副本：去掉内容与身份，不把整包物品广播给其他客户端。 */
    public static ItemStack displayCopy(ItemStack bag) {
        ItemStack out = bag.clone();
        out.setAmount(1);
        NBT.modify(out, (Consumer<ReadWriteItemNBT>) n -> {
            n.removeKey(T_ITEMS);
            n.removeKey(T_ID);
            n.removeKey(MODULES);
        });
        out.editMeta(meta -> meta.lore(null));
        return out;
    }
}

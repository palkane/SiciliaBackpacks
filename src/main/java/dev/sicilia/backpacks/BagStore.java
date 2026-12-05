package dev.sicilia.backpacks;

import de.tr7zw.nbtapi.NBT;
import de.tr7zw.nbtapi.iface.ReadWriteItemNBT;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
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
    public static final String T_FRESH = "sicilia_backpack_fresh";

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

    /** Full deepcopy via Bukkit object streams so nested item NBT survives. */
    private static ItemStack[] read(byte[] data) {
        if (data == null || data.length == 0) {
            return new ItemStack[0];
        }
        try (BukkitObjectInputStream in = new BukkitObjectInputStream(new ByteArrayInputStream(data))) {
            int n = in.readInt();
            ItemStack[] out = new ItemStack[n];
            for (int i = 0; i < n; i++) {
                boolean set = in.readBoolean();
                if (set) {
                    int len = in.readInt();
                    byte[] buf = new byte[len];
                    int read = 0;
                    while (read < len) read += in.read(buf, read, len - read);
                    out[i] = ItemStack.deserializeBytes(buf);
                }
            }
            return out;
        } catch (Exception e) {
            return new ItemStack[0];
        }
    }

    private static byte[] write(ItemStack[] items) {
        try (ByteArrayOutputStream bos = new ByteArrayOutputStream();
             BukkitObjectOutputStream out = new BukkitObjectOutputStream(bos)) {
            out.writeInt(items.length);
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
        } catch (Exception e) {
            return new byte[0];
        }
    }

    public static List<ItemStack> contents(ItemStack bag, int capacity) {
        byte[] data = rawContents(bag);
        ItemStack[] items = read(data);
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < capacity; i++) {
            out.add(i < items.length && items[i] != null ? items[i] : null);
        }
        return out;
    }

    private static byte[] rawContents(ItemStack bag) {
        if (bag == null || bag.getType().isAir()) {
            return new byte[0];
        }
        byte[] data = NBT.get(bag, n -> n.hasTag(T_ITEMS) ? n.getByteArray(T_ITEMS) : new byte[0]);
        return data == null ? new byte[0] : data;
    }

    /** Writes contents back; returns the updated item (original untouched when unchanged). */
    public static ItemStack store(ItemStack bag, List<ItemStack> contents) {
        byte[] data = write(contents.toArray(new ItemStack[0]));
        ItemStack out = bag.clone();
        NBT.modify(out, (Consumer<ReadWriteItemNBT>) n -> {
            if (data.length == 0) {
                n.removeKey(T_ITEMS);
            } else {
                n.setByteArray(T_ITEMS, data);
            }
        });
        return out;
    }

    public static boolean freshFlag(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        Boolean v = NBT.get(item, n -> n.hasTag(T_FRESH) && n.getInteger(T_FRESH) == 1);
        return v != null && v;
    }
}

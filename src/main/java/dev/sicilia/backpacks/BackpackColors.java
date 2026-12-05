package dev.sicilia.backpacks;

import de.tr7zw.nbtapi.NBT;
import java.util.List;
import org.bukkit.Color;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;

/** Three dyeable zones (body / flap / webbing) stored in custom data and fed to item model tints. */
public final class BackpackColors {
    public static final String T_COLORS = "sicilia_backpack_colors";
    public static final String CE_ID = "craftengine:id";

    /** Same references the baked textures were normalised against. */
    public static final int[] DEFAULT = {0x9C6134, 0xBB8350, 0x6F4B2D};
    public static final String[] ZONE_NAMES = {"主体", "翻盖", "织带"};

    private BackpackColors() {
    }

    public static int[] read(ItemStack item) {
        int[] out = DEFAULT.clone();
        if (item == null || item.getType().isAir()) {
            return out;
        }
        int[] raw = NBT.get(item, n -> n.hasTag(T_COLORS) ? n.getIntArray(T_COLORS) : null);
        if (raw != null) {
            for (int i = 0; i < out.length && i < raw.length; i++) {
                out[i] = raw[i] & 0xFFFFFF;
            }
        }
        return out;
    }

    /** Writes colours, item model and CraftEngine identity; returns the updated stack. */
    public static ItemStack paint(ItemStack item, Tier tier, int[] colors) {
        ItemStack out = item.clone();
        int[] copy = colors.clone();
        NBT.modify(out, n -> {
            n.setIntArray(T_COLORS, copy);
            n.setString(CE_ID, "siciliaitems:backpack_tier" + tier.rows);
        });
        ItemMeta meta = out.getItemMeta();
        if (meta != null) {
            meta.setItemModel(new NamespacedKey("minecraft", "siciliaitems/backpacks/tier" + tier.rows));
            CustomModelDataComponent cmd = meta.getCustomModelDataComponent();
            cmd.setColors(List.of(
                    Color.fromRGB(copy[0]),
                    Color.fromRGB(copy[1]),
                    Color.fromRGB(copy[2])));
            meta.setCustomModelDataComponent(cmd);
            out.setItemMeta(meta);
        }
        return out;
    }

    /** Ensures an item (e.g. a CraftEngine recipe result) carries colours and the item model. */
    public static ItemStack ensure(ItemStack item, Tier tier) {
        return paint(item, tier, read(item));
    }

    public static String hex(int rgb) {
        return String.format("#%06X", rgb & 0xFFFFFF);
    }
}

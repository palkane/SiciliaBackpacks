package dev.sicilia.backpacks;

import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** Rebuilds the item lore: tier description + preview of contents (up to 3 lines of item names). */
public final class LoreBuilder {
    private LoreBuilder() {
    }

    public static void apply(ItemStack bag, Tier tier) {
        ItemMeta meta = bag.getItemMeta();
        if (meta == null) {
            return;
        }
        List<Component> lore = new ArrayList<>();
        lore.add(Component.text(tier.description, NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("容量 " + tier.rows + " 行 · " + tier.capacity() + " 格", NamedTextColor.DARK_GRAY)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("Shift+右键 染色", NamedTextColor.DARK_GRAY)
                .decoration(TextDecoration.ITALIC, false));

        List<ItemStack> contents;
        try {
            contents = BagStore.contents(bag, tier.capacity());
        } catch (BagStore.BagDataException e) {
            lore.add(Component.text("（内容无法读取）", NamedTextColor.RED)
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(lore);
            bag.setItemMeta(meta);
            return;
        }
        List<String> names = new ArrayList<>();
        for (ItemStack c : contents) {
            if (c != null && !c.getType().isAir()) {
                String n = displayName(c);
                if (!names.contains(n) && names.size() < 6) {
                    names.add(n);
                }
            }
        }
        if (!names.isEmpty()) {
            lore.add(Component.empty());
            lore.add(Component.text("内容：", NamedTextColor.GRAY)
                    .decoration(TextDecoration.ITALIC, false));
            int shown = 0;
            for (String name : names) {
                lore.add(Component.text("  " + name, NamedTextColor.WHITE)
                        .decoration(TextDecoration.ITALIC, false));
                shown++;
                if (shown >= 3 && names.size() > 3) {
                    int more = names.size() - shown;
                    lore.add(Component.text("  ...还有 " + more + " 种", NamedTextColor.DARK_GRAY)
                            .decoration(TextDecoration.ITALIC, false));
                    break;
                }
            }
        } else {
            lore.add(Component.text("（空）", NamedTextColor.DARK_GRAY)
                    .decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lore);
        bag.setItemMeta(meta);
    }

    private static String displayName(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName()) {
            Component c = meta.displayName();
            if (c != null) {
                net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer plain =
                        net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText();
                return plain.serialize(c);
            }
        }
        return item.getType().name().toLowerCase().replace('_', ' ');
    }
}

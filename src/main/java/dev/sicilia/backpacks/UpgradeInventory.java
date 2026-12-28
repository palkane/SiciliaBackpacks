package dev.sicilia.backpacks;

import io.papermc.paper.datacomponent.DataComponentTypes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import static dev.sicilia.backpacks.QuickMoves.empty;
import static dev.sicilia.backpacks.Upgrade.*;
import static org.bukkit.Material.*;

final class UpgradeInventory {
    static final int MAX_XP = 1_000_000;
    private static final Map<Material, Material> BLOCKS = Map.ofEntries(
            Map.entry(IRON_INGOT, IRON_BLOCK), Map.entry(GOLD_INGOT, GOLD_BLOCK), Map.entry(COPPER_INGOT, COPPER_BLOCK),
            Map.entry(EMERALD, EMERALD_BLOCK), Map.entry(DIAMOND, DIAMOND_BLOCK), Map.entry(COAL, COAL_BLOCK),
            Map.entry(LAPIS_LAZULI, LAPIS_BLOCK), Map.entry(REDSTONE, REDSTONE_BLOCK), Map.entry(WHEAT, HAY_BLOCK),
            Map.entry(RAW_IRON, RAW_IRON_BLOCK), Map.entry(RAW_GOLD, RAW_GOLD_BLOCK), Map.entry(RAW_COPPER, RAW_COPPER_BLOCK));

    static int insert(List<ItemStack> contents, ItemStack item, int amount) {
        for (int i = 0; i < contents.size() && amount > 0; i++) {
            var target = contents.get(i);
            if (empty(target) || !target.isSimilar(item)) continue;
            int add = Math.min(amount, target.getMaxStackSize() - target.getAmount());
            if (add <= 0) continue;
            contents.set(i, target.asQuantity(target.getAmount() + add));
            amount -= add;
        }
        for (int i = 0; i < contents.size() && amount > 0; i++) {
            if (!empty(contents.get(i))) continue;
            int add = Math.min(amount, item.getMaxStackSize());
            contents.set(i, item.asQuantity(add));
            amount -= add;
        }
        return amount;
    }

    static void take(List<ItemStack> contents, int i, int n) {
        var item = contents.get(i);
        contents.set(i, item.getAmount() == n ? null : item.asQuantity(item.getAmount() - n));
    }

    static int find(List<ItemStack> contents, Material type) {
        for (int i = 0; i < contents.size(); i++) {
            var item = contents.get(i);
            if (!empty(item) && item.getType() == type && plain(item)) return i;
        }
        return -1;
    }

    static void compactIfEnabled(List<ItemStack> modules, List<ItemStack> contents) {
        for (var m : modules) if (of(m) == COMPACT && COMPACT.enabled(m)) compact(contents);
    }

    static boolean compact(List<ItemStack> contents) {
        boolean changed = false;
        var amounts = new java.util.EnumMap<Material, Integer>(Material.class);
        for (var item : contents) if (!empty(item) && BLOCKS.containsKey(item.getType()) && plain(item))
            amounts.merge(item.getType(), item.getAmount(), Integer::sum);
        for (var entry : amounts.entrySet()) {
            int blocks = entry.getValue() / 9;
            if (blocks == 0) continue;
            var next = new ArrayList<>(contents);
            int left = blocks * 9;
            for (int i = 0; i < next.size() && left > 0; i++) {
                var item = next.get(i);
                if (empty(item) || item.getType() != entry.getKey() || !plain(item)) continue;
                int n = Math.min(left, item.getAmount());
                take(next, i, n);
                left -= n;
            }
            if (left == 0 && insert(next, ItemStack.of(BLOCKS.get(entry.getKey())), blocks) == 0) {
                Collections.copy(contents, next);
                changed = true;
            }
        }
        return changed;
    }

    static void bucket(Player p, ItemStack m, List<ItemStack> contents, int raw, int capacity) {
        int fluid = get(m, "fluid");
        int step = raw == 11 ? 1 : raw == 13 ? -1 : -Integer.signum(fluid);
        if (!tankAllows(fluid, step, raw == 15, capacity)) {
            p.sendMessage("储液罐已空、装满或液体不同");
            return;
        }
        Material filled = (raw == 15 ? fluid : step) > 0 ? WATER_BUCKET : LAVA_BUCKET;
        var next = new ArrayList<>(contents);
        int i = find(next, raw == 15 ? BUCKET : filled);
        if (i < 0) {
            p.sendMessage("请先把需要的桶放进背包");
            return;
        }
        take(next, i, 1);
        if (insert(next, ItemStack.of(raw == 15 ? filled : BUCKET), 1) != 0) {
            p.sendMessage("背包没有空位");
            return;
        }
        put(m, "fluid", fluid + step);
        Collections.copy(contents, next);
    }

    /** A lowered capacity only stops deposits; what is already stored can always be taken out. */
    static boolean tankAllows(int fluid, int step, boolean take, int capacity) {
        return take ? fluid != 0 : Math.abs(fluid) < capacity && fluid * step >= 0;
    }

    static int points(boolean deposit, int current, int stored, int wanted, int capacity) {
        int n = Math.min(wanted, deposit ? current : stored);
        return Math.max(0, Math.min(n, deposit ? capacity - stored : MAX_XP - current));
    }

    static void experience(Player p, ItemStack m, boolean deposit, boolean all, int step, int capacity) {
        int current = p.calculateTotalExperiencePoints();
        int stored = get(m, "xp");
        int n = points(deposit, current, stored, all ? Integer.MAX_VALUE : step, capacity);
        if (n <= 0) return;
        int delta = deposit ? n : -n;
        p.setExperienceLevelAndProgress(current - delta);
        put(m, "xp", stored + delta);
    }

    static List<ItemStack> discs(List<ItemStack> contents) {
        return contents.stream().filter(item -> !empty(item) && item.hasData(DataComponentTypes.JUKEBOX_PLAYABLE)).toList();
    }
}

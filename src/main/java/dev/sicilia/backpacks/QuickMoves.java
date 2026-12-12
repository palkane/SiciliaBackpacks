package dev.sicilia.backpacks;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

final class QuickMoves {
    private final BagWindow<ItemStack> window;
    private final Inventory top;
    private final Inventory player;
    private final int locked;
    private final int capacity;
    private final int[] emptySlots;
    private int lastRaw;
    private long lastTime;
    private ItemStack lastItem;

    QuickMoves(BagWindow<ItemStack> window, Inventory top, Inventory player, int locked) {
        this.window = window;
        this.top = top;
        this.player = player;
        this.locked = locked;
        capacity = window.contents.size();
        emptySlots = new int[Math.max(capacity, 36)];
    }

    void reset() {
        lastItem = null;
    }

    void remember(int raw, ItemStack item) {
        lastRaw = raw;
        lastItem = item.clone();
        lastTime = System.nanoTime();
    }

    ItemStack consume(int raw) {
        ItemStack previous = lastItem;
        reset();
        return lastRaw == raw && System.nanoTime() - lastTime < 250_000_000L ? previous : null;
    }

    private int playerSlot(int index) {
        return (index - capacity + 9) % 36;
    }

    private ItemStack get(int index) {
        if (index >= capacity) return player.getItem(playerSlot(index));
        int raw = window.raw(index);
        return raw < 0 ? window.contents.get(index) : top.getItem(raw);
    }

    private void set(int index, ItemStack item) {
        if (index >= capacity) {
            player.setItem(playerSlot(index), item);
        } else {
            int raw = window.raw(index);
            if (raw < 0) window.contents.set(index, item);
            else top.setItem(raw, item);
        }
    }

    static boolean empty(ItemStack item) {
        return item == null || item.isEmpty();
    }

    private boolean skip(int index) {
        return index >= capacity && playerSlot(index) == locked;
    }

    private void take(int index, ItemStack item, int count) {
        int left = item.getAmount() - count;
        set(index, left == 0 ? null : item.asQuantity(left));
    }

    private int insert(ItemStack item, int count, boolean intoBag) {
        int limit = item.getMaxStackSize();
        int emptyCount = 0;
        int size = intoBag ? capacity : 36;
        for (int i = 0; i < size && count > 0; i++) {
            int index = intoBag ? i : capacity + 35 - i;
            if (skip(index)) continue;
            ItemStack target = get(index);
            if (empty(target)) {
                emptySlots[emptyCount++] = index;
                if (limit == 1 && emptyCount == count) break;
            } else if (target.getAmount() < limit && target.isSimilar(item)) {
                int added = Math.min(count, limit - target.getAmount());
                set(index, target.asQuantity(target.getAmount() + added));
                count -= added;
            }
        }
        for (int i = 0; i < emptyCount && count > 0; i++) {
            int added = Math.min(count, limit);
            set(emptySlots[i], item.asQuantity(added));
            count -= added;
        }
        return count;
    }

    void deposit(int slot, ItemStack item) {
        int left = insert(item, item.getAmount(), true);
        if (left != item.getAmount()) player.setItem(slot, left == 0 ? null : item.asQuantity(left));
    }

    void moveMatching(ItemStack item, boolean intoBag) {
        int start = intoBag ? capacity : 0;
        int end = intoBag ? capacity + 36 : capacity;
        int count = 0;
        for (int i = start; i < end; i++) {
            if (skip(i)) continue;
            ItemStack source = get(i);
            if (!empty(source) && source.isSimilar(item)) count += source.getAmount();
        }
        int moved = count - insert(item, count, intoBag);
        for (int i = start; i < end && moved > 0; i++) {
            if (skip(i)) continue;
            ItemStack source = get(i);
            if (empty(source) || !source.isSimilar(item)) continue;
            int amount = Math.min(moved, source.getAmount());
            take(i, source, amount);
            moved -= amount;
        }
    }

    ItemStack collect(ItemStack cursor) {
        int limit = cursor.getMaxStackSize();
        int count = cursor.getAmount();
        int full = -1;
        for (int i = 0; i < capacity + 36 && count < limit; i++) {
            if (skip(i)) continue;
            ItemStack item = get(i);
            if (empty(item) || !item.isSimilar(cursor)) continue;
            if (item.getAmount() == limit) {
                if (full < 0) full = i;
                continue;
            }
            int amount = Math.min(item.getAmount(), limit - count);
            take(i, item, amount);
            count += amount;
        }
        if (full >= 0 && count < limit) {
            take(full, get(full), limit - count);
            count = limit;
        }
        return count == cursor.getAmount() ? cursor : cursor.asQuantity(count);
    }
}

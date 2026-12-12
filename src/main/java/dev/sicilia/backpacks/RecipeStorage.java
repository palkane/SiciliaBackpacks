package dev.sicilia.backpacks;

import io.papermc.paper.inventory.recipe.ItemOrExact;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.StackedItemContents;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

final class RecipeStorage extends Inventory {
    private final List<Slot> slots;
    private final int playerSize;
    private final Predicate<ItemStack> accepts;

    RecipeStorage(ServerPlayer owner, List<Slot> slots, int playerSize, Predicate<ItemStack> accepts) {
        super(owner, new EntityEquipment());
        this.slots = slots;
        this.playerSize = playerSize;
        this.accepts = accepts;
    }

    @Override public NonNullList<ItemStack> getNonEquipmentItems() {
        var items = NonNullList.<ItemStack>createWithCapacity(slots.size());
        for (var slot : slots) items.add(slot.getItem());
        return items;
    }

    @Override public ItemStack getItem(int index) { return slots.get(index).getItem(); }
    @Override public ItemStack removeItem(int index, int count) { return slots.get(index).remove(count); }
    @Override public ItemStack removeItemNoUpdate(int index) {
        var slot = slots.get(index);
        return slot.container.removeItemNoUpdate(slot.getContainerSlot());
    }

    @Override public void fillStackedContents(StackedItemContents contents) {
        for (var slot : slots) contents.accountSimpleStack(slot.getItem());
    }

    @Override public int findSlotMatchingCraftingIngredient(ItemOrExact key, ItemStack existing) {
        for (int i = 0; i < slots.size(); i++) {
            var item = getItem(i);
            if (item.isEmpty() || !key.matches(item) || key instanceof ItemOrExact.Item && !isUsableForCrafting(item)) continue;
            if (existing.isEmpty() || ItemStack.isSameItemSameComponents(existing, item)) return i;
        }
        return -1;
    }

    @Override public int getSlotWithRemainingSpace(ItemStack item) {
        int limit = accepts.test(item) ? slots.size() : playerSize;
        for (int i = 0; i < limit; i++) {
            var target = getItem(i);
            if (ItemStack.isSameItemSameComponents(item, target) && target.getCount() < target.getMaxStackSize()) return i;
        }
        return -1;
    }

    boolean canClear(List<Slot> inputs) {
        var preview = getNonEquipmentItems();
        for (var slot : inputs) {
            if (slot.hasItem() && insert(slot.getItem(), preview) > 0) return false;
        }
        return true;
    }

    private int insert(ItemStack item, List<ItemStack> preview) {
        int left = item.getCount();
        if (item.isEmpty()) return 0;
        int limit = accepts.test(item) ? slots.size() : playerSize;
        for (int pass = 0; pass < 2 && left > 0; pass++) {
            for (int i = 0; i < limit && left > 0; i++) {
                var target = preview == null ? getItem(i) : preview.get(i);
                if (target.isEmpty() != (pass == 1)) continue;
                if (!target.isEmpty() && !ItemStack.isSameItemSameComponents(target, item)) continue;
                int count = Math.min(left, item.getMaxStackSize() - target.getCount());
                if (count <= 0) continue;
                var next = item.copyWithCount(target.getCount() + count);
                if (preview == null) slots.get(i).set(next);
                else preview.set(i, next);
                left -= count;
            }
        }
        return left;
    }

    @Override public void placeItemBackInInventory(ItemStack item, boolean notify, Prediction prediction) {
        if (!item.isEmpty()) item.setCount(insert(item, null));
    }
}

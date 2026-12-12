package dev.sicilia.backpacks;

import io.papermc.paper.inventory.recipe.ItemOrExact;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.StackedItemContents;
import net.minecraft.world.item.ItemStack;

final class RecipeStorage extends Inventory {
    private final SimpleContainer bag;

    RecipeStorage(ServerPlayer owner, SimpleContainer bag) {
        super(owner, new EntityEquipment());
        this.bag = bag;
    }

    @Override public NonNullList<ItemStack> getNonEquipmentItems() { return bag.getItems(); }
    @Override public ItemStack getItem(int slot) { return bag.getItem(slot); }
    @Override public ItemStack removeItem(int slot, int count) { return bag.removeItem(slot, count); }
    @Override public ItemStack removeItemNoUpdate(int slot) { return bag.removeItemNoUpdate(slot); }

    @Override public void fillStackedContents(StackedItemContents contents) {
        for (var item : bag.getItems()) contents.accountSimpleStack(item);
    }

    @Override public int findSlotMatchingCraftingIngredient(ItemOrExact key, ItemStack existing) {
        for (int i = 0; i < bag.getContainerSize(); i++) {
            var item = bag.getItem(i);
            if (item.isEmpty() || !key.matches(item) || key instanceof ItemOrExact.Item && !isUsableForCrafting(item)) continue;
            if (existing.isEmpty() || ItemStack.isSameItemSameComponents(existing, item)) return i;
        }
        return -1;
    }

    @Override public int getSlotWithRemainingSpace(ItemStack item) {
        for (int i = 0; i < bag.getContainerSize(); i++) {
            var target = bag.getItem(i);
            if (ItemStack.isSameItemSameComponents(item, target) && target.getCount() < target.getMaxStackSize()) return i;
        }
        return -1;
    }

    @Override public void placeItemBackInInventory(ItemStack item, boolean notify, Prediction prediction) {
        var left = bag.addItem(item);
        item.setCount(left.getCount());
    }
}

package dev.sicilia.backpacks;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

/** Marks the open travel-backpack window so clicks can be identified without title matching. */
public final class BackpackHolder implements InventoryHolder {
    @Override
    public @NotNull Inventory getInventory() {
        throw new UnsupportedOperationException();
    }
}

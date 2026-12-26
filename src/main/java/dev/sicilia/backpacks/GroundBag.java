package dev.sicilia.backpacks;

import java.util.Arrays;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.joml.Matrix4f;

/** The hitbox owns the item. Its passenger only carries a stripped visual copy. */
final class GroundBag {
    private static final NamespacedKey OWNER = new NamespacedKey("siciliabackpacks", "owner");
    private static final NamespacedKey BAG = new NamespacedKey("siciliabackpacks", "bag");
    private static final float HEIGHT = 13f / 16;
    private final Interaction hitbox;
    private byte[] saved;
    private ItemStack item;

    GroundBag(Interaction hitbox) {
        this.hitbox = hitbox;
        saved = hitbox.getPersistentDataContainer().get(BAG, PersistentDataType.BYTE_ARRAY);
        if (saved == null) throw new IllegalStateException("缺少地面背包数据");
        item = ItemStack.deserializeBytes(saved);
        if (item.getAmount() != 1 || BagStore.tierOf(item) == null || BagStore.bagId(item).isEmpty()) {
            throw new IllegalStateException("无效的地面背包");
        }
    }

    static boolean placed(Interaction entity) {
        return entity.getPersistentDataContainer().has(OWNER, PersistentDataType.STRING);
    }

    static boolean owns(Player player, Interaction entity) {
        return player.getUniqueId().toString().equals(entity.getPersistentDataContainer().get(OWNER, PersistentDataType.STRING));
    }

    boolean reachable(Player player) {
        return hitbox.isValid() && hitbox.getWorld() == player.getWorld() && owns(player, hitbox)
                && hitbox.getLocation().distanceSquared(player.getLocation()) <= 36;
    }

    ItemStack read() {
        return item.clone();
    }

    boolean save(Player player, ItemStack updated) {
        if (!hitbox.isValid() || !owns(player, hitbox)) return false;
        var data = hitbox.getPersistentDataContainer();
        if (!Arrays.equals(saved, data.get(BAG, PersistentDataType.BYTE_ARRAY))) return false;
        if (!updated.equals(item)) {
            byte[] next = updated.serializeAsBytes();
            data.set(BAG, PersistentDataType.BYTE_ARRAY, next);
            saved = next;
            item = updated.clone();
        }
        return true;
    }

    boolean collect(Player player) {
        var inventory = player.getInventory();
        int slot = inventory.getItemInMainHand().isEmpty() ? inventory.getHeldItemSlot() : inventory.firstEmpty();
        if (slot < 0 || !reachable(player)) return false;
        inventory.setItem(slot, item);
        hitbox.getPersistentDataContainer().remove(BAG);
        hitbox.getPersistentDataContainer().remove(OWNER);
        for (var part : hitbox.getPassengers()) if (part instanceof ItemDisplay) part.remove();
        hitbox.remove();
        return true;
    }

    static boolean place(Player player, Block support, Location at, ItemStack held) {
        var world = at.getWorld();
        var bag = BagStore.bindId(held);
        byte[] bytes = bag.serializeAsBytes();
        var hitbox = world.createEntity(at, Interaction.class);
        hitbox.setInteractionWidth(.75f);
        hitbox.setInteractionHeight(HEIGHT);
        hitbox.setResponsive(true);
        hitbox.setInvulnerable(true);
        hitbox.setPersistent(true);
        if (!new EntityPlaceEvent(hitbox, player, support, BlockFace.UP, EquipmentSlot.HAND).callEvent()) return false;

        boolean committed = false;
        ItemDisplay display = null;
        try {
            world.addEntity(hitbox);
            if (!hitbox.isValid()) return false;
            display = world.spawn(at, ItemDisplay.class, view -> {
                view.setPersistent(true);
                view.setInvulnerable(true);
                view.setItemStack(BagStore.displayCopy(bag));
                view.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                // Passenger origin is atop the hitbox; the six models span y=1..14 of 16.
                view.setTransformationMatrix(new Matrix4f().translation(0, 7f / 16 - HEIGHT, 0));
            });
            if (!display.isValid() || !hitbox.addPassenger(display)) return false;
            if (!player.isOnline() || player.isDead() || player.getWorld() != world || !hitbox.isValid()
                    || !at.getBlock().isEmpty() || !held.equals(player.getInventory().getItemInMainHand())) return false;
            var data = hitbox.getPersistentDataContainer();
            data.set(BAG, PersistentDataType.BYTE_ARRAY, bytes);
            data.set(OWNER, PersistentDataType.STRING, player.getUniqueId().toString());
            player.getInventory().setItemInMainHand(null);
            committed = true;
            return true;
        } finally {
            if (!committed) {
                if (display != null) display.remove();
                hitbox.remove();
            }
        }
    }
}

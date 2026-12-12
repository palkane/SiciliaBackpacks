package dev.sicilia.backpacks;

import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.*;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;

import static dev.sicilia.backpacks.Upgrade.*;

final class Stove {
    final AbstractFurnaceBlockEntity slots;
    final SimpleContainerData data = new SimpleContainerData(4);
    private final ServerLevel level;
    private final org.bukkit.inventory.ItemStack module;
    private final java.util.function.ToIntFunction<ItemStack> burn;
    private ItemStack previous = ItemStack.EMPTY;
    private ItemStack product = ItemStack.EMPTY;
    private float xpPerItem;
    private int heat, duration, progress, total;
    private float experience;
    private long clock;

    Stove(ServerLevel level, Upgrade type, org.bukkit.inventory.ItemStack module) {
        this.level = level;
        this.module = module;
        switch (type) {
            case FURNACE -> {
                var furnace = new FurnaceBlockEntity(BlockPos.ZERO, Blocks.FURNACE.defaultBlockState()) {
                    int duration(ItemStack fuel) { return getBurnDuration(Stove.this.level, fuel); }
                };
                slots = furnace;
                burn = furnace::duration;
            }
            case BLAST -> {
                var furnace = new BlastFurnaceBlockEntity(BlockPos.ZERO, Blocks.BLAST_FURNACE.defaultBlockState()) {
                    int duration(ItemStack fuel) { return getBurnDuration(Stove.this.level, fuel); }
                };
                slots = furnace;
                burn = furnace::duration;
            }
            case SMOKE -> {
                var furnace = new SmokerBlockEntity(BlockPos.ZERO, Blocks.SMOKER.defaultBlockState()) {
                    int duration(ItemStack fuel) { return getBurnDuration(Stove.this.level, fuel); }
                };
                slots = furnace;
                burn = furnace::duration;
            }
            default -> throw new IllegalArgumentException(type.name());
        }
        var p = module.getPersistentDataContainer();
        var items = BagStore.read(p.get(key("stove"), PersistentDataType.BYTE_ARRAY));
        if (items.length != 0 && items.length != 3) throw new BagStore.BagDataException("炉具数据异常", null);
        for (int i = 0; i < items.length; i++) slots.setItem(i, CraftItemStack.asNMSCopy(items[i]));
        updateInput(slots.getItem(0));
        heat = get(module, "heat");
        duration = Math.max(heat, get(module, "duration"));
        progress = get(module, "progress");
        experience = p.getOrDefault(key("reward"), PersistentDataType.FLOAT, 0f);
        clock = p.getOrDefault(key("clock"), PersistentDataType.LONG, now());
        advance();
    }

    private long now() {
        return System.currentTimeMillis() / 50;
    }

    boolean cooks(ItemStack item) {
        return !item.isEmpty() && slots.quickCheck.getRecipeFor(new SingleRecipeInput(item), level).isPresent();
    }

    private boolean ignite() {
        var fuel = slots.getItem(1);
        if (fuel.isEmpty() || !plain(CraftItemStack.asBukkitMirror(fuel))) return false;
        int ticks = burn.applyAsInt(fuel);
        if (ticks <= 0) return false;
        var remainder = fuel.getItem().getCraftingRemainder();
        fuel.shrink(1);
        if (fuel.isEmpty() && remainder != null) slots.setItem(1, remainder.create());
        duration = heat = ticks;
        return true;
    }

    private void updateInput(ItemStack input) {
        previous = input.copy();
        progress = 0;
        total = 0;
        product = ItemStack.EMPTY;
        if (input.isEmpty() || !plain(CraftItemStack.asBukkitMirror(input))) return;
        var single = new SingleRecipeInput(input);
        var recipe = slots.quickCheck.getRecipeFor(single, level).orElse(null);
        if (recipe == null) return;
        total = Math.max(1, recipe.value().cookingTime());
        product = recipe.value().assemble(single);
        xpPerItem = recipe.value().experience();
    }

    void advance() {
        long now = now();
        int ticks = Math.clamp(now - clock, 0, 1_000_000);
        clock = now;
        var input = slots.getItem(0);
        if (!ItemStack.isSameItemSameComponents(input, previous)) updateInput(input);
        while (ticks > 0 && !input.isEmpty() && !product.isEmpty()) {
            var out = slots.getItem(2);
            if (!out.isEmpty() && (!ItemStack.isSameItemSameComponents(out, product)
                    || out.getCount() + product.getCount() > out.getMaxStackSize())) break;
            if (heat == 0 && !ignite()) break;
            int step = Math.min(ticks, Math.min(heat, Math.max(1, total - progress)));
            heat -= step;
            ticks -= step;
            progress += step;
            if (progress < total) continue;
            progress = 0;
            if (out.isEmpty()) slots.setItem(2, product.copy());
            else out.grow(product.getCount());
            if (input.is(Items.WET_SPONGE) && slots.getItem(1).is(Items.BUCKET))
                slots.setItem(1, new ItemStack(Items.WATER_BUCKET));
            input.shrink(1);
            experience += xpPerItem;
        }
        heat = Math.max(0, heat - ticks);
        progress = Math.max(0, progress - ticks * 2);
        data.set(0, heat);
        data.set(1, duration);
        data.set(2, progress);
        data.set(3, total);
    }

    void reward(Player player) {
        int amount = (int) Math.floor(experience + Math.random());
        experience = 0;
        if (amount > 0) player.giveExp(amount);
    }

    void save() {
        advance();
        var contents = new ArrayList<org.bukkit.inventory.ItemStack>(3);
        for (int i = 0; i < 3; i++) contents.add(CraftItemStack.asBukkitCopy(slots.getItem(i)));
        byte[] encoded = BagStore.write(contents);
        module.editPersistentDataContainer(p -> {
            p.set(key("stove"), PersistentDataType.BYTE_ARRAY, encoded);
            p.set(key("clock"), PersistentDataType.LONG, clock);
            p.set(key("heat"), PersistentDataType.INTEGER, heat);
            p.set(key("duration"), PersistentDataType.INTEGER, duration);
            p.set(key("progress"), PersistentDataType.INTEGER, progress);
            p.set(key("reward"), PersistentDataType.FLOAT, experience);
        });
    }
}

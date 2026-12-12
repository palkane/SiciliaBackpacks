package dev.sicilia.backpacks;

import java.util.*;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.*;

import static dev.sicilia.backpacks.Upgrade.*;
import static dev.sicilia.backpacks.UpgradeInventory.*;

final class Stove {
    static final List<Upgrade> TYPES = List.of(FURNACE, SMOKE, BLAST);
    private final Map<Upgrade, List<CookingRecipe<?>>> recipes = new EnumMap<>(Upgrade.class);

    void invalidate() {
        recipes.clear();
    }

    CookingRecipe<?> recipe(Upgrade type, ItemStack input) {
        if (recipes.isEmpty()) {
            for (var t : TYPES) recipes.put(t, new ArrayList<>());
            Bukkit.recipeIterator().forEachRemaining(recipe -> {
                if (!(recipe instanceof CookingRecipe<?> r) || !r.getKey().getNamespace().equals("minecraft")) return;
                if (r instanceof FurnaceRecipe) recipes.get(FURNACE).add(r);
                else if (r instanceof SmokingRecipe) recipes.get(SMOKE).add(r);
                else if (r instanceof BlastingRecipe) recipes.get(BLAST).add(r);
            });
        }
        for (var recipe : recipes.get(type)) if (recipe.getInputChoice().test(input)) return recipe;
        return null;
    }

    private int now() {
        return (int) (System.currentTimeMillis() / 50);
    }

    boolean ready(ItemStack module) {
        int due = get(module, "due");
        return !sample(module, 0).isEmpty() && (due == 0 || now() - due >= 0);
    }

    boolean cook(Upgrade type, ItemStack module, List<ItemStack> contents) {
        Material material = Material.matchMaterial(sample(module, 0));
        if (material == null) return false;
        int input = find(contents, material);
        if (input < 0) return false;
        var recipe = recipe(type, contents.get(input));
        if (recipe == null) return false;
        int cost = Math.max(1, recipe.getCookingTime());
        var next = new ArrayList<>(contents);
        take(next, input, 1);
        int heat = get(module, "heat");
        if (heat < cost) {
            int fuel = find(next, Material.COAL);
            if (fuel < 0) fuel = find(next, Material.CHARCOAL);
            if (fuel < 0) return false;
            take(next, fuel, 1);
            heat += type == FURNACE ? 1600 : 800;
        }
        var output = recipe.getResult();
        if (heat < cost || insert(next, output, output.getAmount()) != 0) return false;
        if (get(module, "due") != 0) {
            Collections.copy(contents, next);
            put(module, "heat", heat - cost);
        }
        put(module, "due", now() + cost);
        return true;
    }
}

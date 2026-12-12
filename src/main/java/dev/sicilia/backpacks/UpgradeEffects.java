package dev.sicilia.backpacks;

import io.papermc.paper.datacomponent.DataComponentTypes;
import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Barrel;
import org.bukkit.block.Chest;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;

import static dev.sicilia.backpacks.QuickMoves.empty;
import static dev.sicilia.backpacks.Upgrade.*;
import static dev.sicilia.backpacks.UpgradeInventory.*;

final class UpgradeEffects implements Listener {
    private final BackpacksPlugin plugin;
    private final Map<UUID, Loadout> cache = new HashMap<>();
    private final Map<UUID, Sound> songs = new HashMap<>();
    private final Map<UUID, Idle> idle = new HashMap<>();
    private record Idle(ItemStack bag, int food, int retry) {}
    private final Set<UUID> writing = new HashSet<>();
    private final SleepingBags sleeping = new SleepingBags();
    private record Loadout(byte[] data, Tier tier, List<ItemStack> list, Map<Upgrade, ItemStack> enabled) {}

    UpgradeEffects(BackpacksPlugin plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(sleeping, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::pulse, 20, 10);
    }

    private final class Access {
        final Player p;
        final BackpackGui.Target target;
        final ItemStack bag;
        final Loadout loadout;
        List<ItemStack> contents;

        Access(Player p, BackpackGui.Target target, ItemStack bag, Loadout loadout) {
            this.p = p;
            this.target = target;
            this.bag = bag.clone();
            this.loadout = loadout;
        }

        List<ItemStack> items() {
            if (contents == null) contents = BagStore.contents(bag, loadout.tier.capacity());
            return contents;
        }

        ItemStack module(Upgrade type) {
            return loadout.enabled.get(type);
        }

        boolean acceptsItem(ItemStack item) {
            return plugin.gui().refusal(item) == null && accepts(loadout.list, item);
        }

        boolean save(List<ItemStack> modules) {
            if (plugin.gui().busy(p) || !bag.equals(BackpackGui.read(p, target)) || !writing.add(p.getUniqueId())) return false;
            try {
                compactIfEnabled(loadout.list, items());
                var next = BagStore.store(bag, contents);
                if (modules != null) next = BagStore.withModules(next, modules);
                if (target.accessory()) return AccessoryBridge.equip(p, target.index(), next);
                p.getInventory().setItem(target.index(), next);
                return true;
            } finally {
                writing.remove(p.getUniqueId());
            }
        }
    }

    private boolean allowed(Player p) {
        return p.isOnline() && !p.isDead() && p.getGameMode() != GameMode.SPECTATOR
                && RaidGuard.worldAllowed(p, plugin.allowedWorlds()) && !RaidGuard.inRaid(p);
    }

    private Access access(Player p) {
        if (plugin.gui().busy(p) || writing.contains(p.getUniqueId()) || !allowed(p)) return null;
        var inv = p.getInventory();
        var target = BackpackGui.Target.accessory(AccessoryBridge.index(p));
        var bag = target.index() < 0 ? null : BackpackGui.read(p, target);
        if (BagStore.tier(bag) == 0) {
            target = BackpackGui.Target.inventory(inv.getHeldItemSlot());
            bag = inv.getItemInMainHand();
            if (BagStore.tier(bag) == 0) {
                target = BackpackGui.Target.inventory(40);
                bag = inv.getItemInOffHand();
            }
        }
        var tier = BagStore.tierOf(bag);
        if (tier == null || bag.getAmount() != 1) return null;
        byte[] data = BagStore.moduleData(bag);
        if (data.length == 0) return null;
        Loadout entry = cache.get(p.getUniqueId());
        if (entry == null || entry.tier != tier || !Arrays.equals(entry.data, data)) {
            var list = BagStore.modules(data, tier);
            var enabled = new EnumMap<Upgrade, ItemStack>(Upgrade.class);
            for (var item : list) {
                var type = of(item);
                if (type != null && type.enabled(item)) enabled.put(type, item);
            }
            entry = new Loadout(data, tier, list, enabled);
            cache.put(p.getUniqueId(), entry);
        }
        return new Access(p, target, bag, entry);
    }

    private static boolean permits(ItemStack module, ItemStack item) {
        return module != null && matches(module, item) == (get(module, "allow") == 1);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void pickup(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player p)) return;
        Access a = access(p);
        if (a == null) return;
        Item entity = event.getItem();
        var stack = entity.getItemStack().clone();
        stack.setAmount(stack.getAmount() + event.getRemaining());
        if (!a.acceptsItem(stack) || !entity.canPlayerPickup()
                || entity.getOwner() != null && !p.getUniqueId().equals(entity.getOwner())) return;
        var trash = a.module(VOID);
        if (trash != null && plain(stack) && matches(trash, stack)) {
            event.setCancelled(true);
            entity.remove();
            return;
        }
        if (!permits(a.module(PICKUP), stack)) return;
        int left = insert(a.items(), stack, stack.getAmount());
        if (left == stack.getAmount() || !a.save(null)) return;
        event.setCancelled(true);
        p.playPickupItemAnimation(entity, stack.getAmount() - left);
        if (left == 0) entity.remove();
        else entity.setItemStack(stack.asQuantity(left));
    }

    private void magnet(Access a, ItemStack magnet) {
        Player p = a.p;
        int r = 3 + get(magnet, "radius");
        int moved = 0;
        for (var entity : p.getWorld().getNearbyEntitiesByType(Item.class, p.getLocation(), r)) {
            if (!entity.canPlayerPickup() || entity.getPickupDelay() > 0 || !entity.isValid()
                    || entity.getOwner() != null && !entity.getOwner().equals(p.getUniqueId())
                    || entity.getThrower() != null && entity.getTicksLived() < 80
                    || !p.canSee(entity) || !p.hasLineOfSight(entity)) continue;
            var delta = p.getLocation().add(0, 0.6, 0).toVector().subtract(entity.getLocation().toVector());
            if (delta.lengthSquared() > r * r || delta.lengthSquared() < 0.3) continue;
            var item = entity.getItemStack();
            if (!permits(magnet, item) || !a.acceptsItem(item)) continue;
            entity.setVelocity(delta.normalize().multiply(0.45));
            if (++moved >= 16) break;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void place(BlockPlaceEvent event) {
        if (event.canBuild()) refill(event.getPlayer(), event.getHand(), event.getItemInHand());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void consume(PlayerItemConsumeEvent event) {
        refill(event.getPlayer(), event.getHand(), event.getItem());
    }

    private void refill(Player p, EquipmentSlot hand, ItemStack original) {
        if (original.getAmount() > 1 || p.getGameMode() == GameMode.CREATIVE || empty(original)) return;
        int slot = hand == EquipmentSlot.OFF_HAND ? 40 : p.getInventory().getHeldItemSlot();
        var wanted = original.clone();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline() || !empty(p.getInventory().getItem(slot))) return;
            var a = access(p);
            if (a == null || !permits(a.module(REFILL), wanted)) return;
            var items = a.items();
            for (int i = 0; i < items.size(); i++) {
                var source = items.get(i);
                if (empty(source) || !source.isSimilar(wanted)) continue;
                items.set(i, null);
                if (a.save(null)) p.getInventory().setItem(slot, source);
                return;
            }
        });
    }

    private static final Set<Material> FOOD = EnumSet.of(Material.BREAD, Material.APPLE, Material.CARROT,
            Material.GOLDEN_CARROT, Material.BAKED_POTATO, Material.COOKED_BEEF, Material.COOKED_PORKCHOP,
            Material.COOKED_MUTTON, Material.COOKED_CHICKEN, Material.COOKED_RABBIT, Material.COOKED_COD,
            Material.COOKED_SALMON, Material.PUMPKIN_PIE, Material.MELON_SLICE, Material.DRIED_KELP, Material.COOKIE);

    private boolean feed(Access a, ItemStack module) {
        var p = a.p;
        if (p.getFoodLevel() > 10 + get(module, "food") || p.getGameMode() == GameMode.CREATIVE || p.hasActiveItem()) return false;
        for (int i = 0; i < a.items().size(); i++) {
            var food = a.items().get(i);
            if (empty(food) || !FOOD.contains(food.getType()) || !plain(food) || !permits(module, food)) continue;
            var properties = food.getData(DataComponentTypes.FOOD);
            if (properties == null) continue;
            int level = Math.min(20, properties.nutrition() + p.getFoodLevel());
            var change = new FoodLevelChangeEvent(p, level, food.asOne());
            if (!change.callEvent() || change.getFoodLevel() <= p.getFoodLevel()) return false;
            take(a.items(), i, 1);
            if (!a.save(null)) return false;
            p.setFoodLevel(Math.min(20, change.getFoodLevel()));
            p.setSaturation(Math.min(p.getFoodLevel(), p.getSaturation() + properties.saturation()));
            p.playSound(p, p.getEatingSound(food), 0.6f, 1);
            return true;
        }
        return false;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void container(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player p)) return;
        var inv = event.getInventory();
        var holder = inv.getHolder(false);
        if (!(holder instanceof Chest || holder instanceof Barrel || holder instanceof DoubleChest)) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline() || p.getOpenInventory().getTopInventory() != inv || inv.getViewers().size() != 1) return;
            var location = inv.getLocation();
            if (location == null || location.getWorld() != p.getWorld() || location.distanceSquared(p.getLocation()) > 36) return;
            var a = access(p);
            if (a == null) return;
            var deposit = a.module(DEPOSIT);
            var restock = a.module(RESTOCK);
            if (deposit == null && restock == null) return;
            var box = Arrays.asList(inv.getStorageContents());
            boolean dirty = deposit != null && transfer(a, a.items(), box, deposit, false);
            if (restock != null) dirty |= transfer(a, box, a.items(), restock, true);
            if (dirty && a.save(null)) inv.setStorageContents(box.toArray(ItemStack[]::new));
        });
    }

    private boolean transfer(Access a, List<ItemStack> from, List<ItemStack> to, ItemStack module, boolean restock) {
        boolean changed = false;
        for (int i = 0; i < from.size(); i++) {
            var item = from.get(i);
            if (empty(item) || !matches(module, item)) continue;
            int n = item.getAmount();
            if (restock) {
                if (!a.acceptsItem(item) || a.module(DEPOSIT) != null && matches(a.module(DEPOSIT), item)) continue;
                int total = 0;
                for (var existing : to) if (!empty(existing) && existing.isSimilar(item)) total += existing.getAmount();
                n = Math.min(n, item.getMaxStackSize() - total);
            }
            if (n <= 0) continue;
            int moved = n - insert(to, item, n);
            if (moved == 0) continue;
            take(from, i, moved);
            changed = true;
        }
        return changed;
    }

    private void pulse() {
        sleeping.tick();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getType() != InventoryType.CRAFTING) continue;
            try {
                var a = access(p);
                if (a == null) continue;
                if (a.module(MAGNET) != null) magnet(a, a.module(MAGNET));
                var feed = a.module(FEED);
                boolean hungry = feed != null && p.getFoodLevel() <= 10 + get(feed, "food");
                if (!hungry) continue;
                UUID id = p.getUniqueId();
                var last = idle.get(id);
                int now = Bukkit.getCurrentTick();
                if (last != null && now - last.retry < 0 && last.food == p.getFoodLevel()
                        && last.bag.equals(a.bag)) continue;
                idle.remove(id);
                if (!feed(a, feed)) idle.put(id, new Idle(a.bag, p.getFoodLevel(), now + 100));
            } catch (BagStore.BagDataException ex) {
                plugin.getLogger().warning(p.getName() + " 的背包拓展无法读取：" + ex.getMessage());
            }
        }
    }

    void play(Player p, ItemStack disc) {
        Sound old = songs.remove(p.getUniqueId());
        if (old != null) p.stopSound(old, SoundCategory.RECORDS);
        if (disc == null) return;
        var playable = disc.getData(DataComponentTypes.JUKEBOX_PLAYABLE);
        if (playable == null) return;
        Sound sound = playable.jukeboxSong().getSound();
        songs.put(p.getUniqueId(), sound);
        p.playSound(p, sound, SoundCategory.RECORDS, 1, 1);
    }

    void sleep(Player p, BackpackGui.Session s) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!allowed(p) || p.getOpenInventory().getTopInventory() != s.inventory()
                    || !s.panel().active() || !s.bagId().equals(BagStore.bagId(BackpackGui.read(p, s.target())))) return;
            p.closeInventory();
            if (!s.bagId().equals(BagStore.bagId(BackpackGui.read(p, s.target())))) return;
            sleeping.enter(p);
        });
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        songs.remove(id);
        cache.remove(id);
        idle.remove(id);
    }

    @EventHandler
    public void changedWorld(PlayerChangedWorldEvent event) {
        play(event.getPlayer(), null);
    }

    void stop() {
        sleeping.stop();
        for (Player p : Bukkit.getOnlinePlayers()) play(p, null);
    }
}

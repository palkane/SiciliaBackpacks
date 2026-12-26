package dev.sicilia.backpacks;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.flags.Flags;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockSupport;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.util.BoundingBox;

final class BackpackInteraction implements Listener {
    private final BackpacksPlugin plugin;

    BackpackInteraction(BackpacksPlugin plugin) {
        this.plugin = plugin;
    }

    private boolean allowed(Player p) {
        if (p.isDead() || p.getGameMode() == GameMode.SPECTATOR || plugin.gui().busy(p)) return false;
        if (!RaidGuard.worldAllowed(p, plugin.allowedWorlds())) {
            warn(p, "背包只能在主世界使用");
            return false;
        }
        if (RaidGuard.inRaid(p)) {
            warn(p, "副本里不能整理随身背包");
            return false;
        }
        return true;
    }

    // Reserve the gesture before accessory quick-equip. Air clicks can start with block use already denied.
    @EventHandler(priority = EventPriority.LOW)
    public void held(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || !event.getAction().isRightClick()
                || event.useItemInHand() == Event.Result.DENY || BagStore.tierOf(event.getItem()) == null) return;
        Player p = event.getPlayer();
        boolean denied = event.useInteractedBlock() == Event.Result.DENY;
        event.setCancelled(true);
        if (!allowed(p)) return;
        var inv = p.getInventory();
        var held = inv.getItemInMainHand();
        if (held.getAmount() != 1 || !held.equals(event.getItem())) return;
        if (!p.isSneaking()) {
            plugin.gui().open(p, inv.getHeldItemSlot());
        } else if (event.getAction() == Action.RIGHT_CLICK_AIR) {
            plugin.dyeMenu().open(p, inv.getHeldItemSlot());
        } else if (denied || p.getGameMode() == GameMode.ADVENTURE) {
            warn(p, "这里不能放下背包");
        } else {
            var support = event.getClickedBlock();
            if (support == null || event.getBlockFace() != BlockFace.UP
                    || support.getY() + 1 >= p.getWorld().getMaxHeight()
                    || !support.getBlockData().isFaceSturdy(BlockFace.UP, BlockSupport.FULL)) {
                warn(p, "请对准平整的地面");
                return;
            }
            var target = support.getRelative(BlockFace.UP);
            var at = target.getLocation().add(.5, 0, .5);
            at.setYaw(p.getLocation().getYaw());
            if (!target.isEmpty() || !at.getWorld().getNearbyEntities(BoundingBox.of(target),
                    e -> e instanceof Interaction || e instanceof org.bukkit.entity.LivingEntity
                            || e instanceof org.bukkit.entity.Vehicle).isEmpty()) {
                warn(p, "这里没有空间放背包");
                return;
            }
            if (!at.getWorld().getWorldBorder().isInside(at) || !canBuild(p, at)
                    || !GroundBag.place(p, support, at, held.clone())) {
                warn(p, "这里不能放下背包");
                return;
            }
            at.getWorld().playSound(at, Sound.BLOCK_WOOL_PLACE, .8f, 1f);
            p.sendActionBar(Component.text("右键打开 · Shift + 右键收回", NamedTextColor.GOLD));
        }
    }

    private static boolean canBuild(Player p, Location at) {
        if (!Bukkit.getPluginManager().isPluginEnabled("WorldGuard")) return true;
        var platform = WorldGuard.getInstance().getPlatform();
        var actor = WorldGuardPlugin.inst().wrapPlayer(p);
        return platform.getSessionManager().hasBypass(actor, BukkitAdapter.adapt(at.getWorld()))
                || platform.getRegionContainer().createQuery().testBuild(BukkitAdapter.adapt(at), actor, Flags.BLOCK_PLACE);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void placed(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof Interaction hitbox) || !GroundBag.placed(hitbox)) return;
        event.setCancelled(true);
        Player p = event.getPlayer();
        if (event.getHand() != EquipmentSlot.HAND || !allowed(p)) return;
        if (!GroundBag.owns(p, hitbox)) {
            warn(p, "这不是你的背包");
            return;
        }
        GroundBag bag;
        try {
            bag = new GroundBag(hitbox);
        } catch (RuntimeException ex) {
            plugin.getLogger().log(Level.SEVERE, "地面背包读取失败：" + hitbox.getUniqueId(), ex);
            warn(p, "背包数据无法读取，请联系管理员");
            return;
        }
        if (!bag.reachable(p)) return;
        if (!p.isSneaking()) {
            plugin.gui().open(p, BackpackGui.Target.placed(bag));
        } else if (bag.collect(p)) {
            p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, .7f, 1f);
        } else {
            warn(p, "物品栏已满，腾出一格再收回");
        }
    }

    private static void warn(Player p, String text) {
        p.sendActionBar(Component.text(text, NamedTextColor.RED));
    }
}

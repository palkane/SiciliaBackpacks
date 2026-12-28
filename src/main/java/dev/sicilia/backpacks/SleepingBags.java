package dev.sicilia.backpacks;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.world.ClockTimeSkipEvent;
import org.bukkit.event.world.TimeSkipEvent;

final class SleepingBags implements Listener {
    private record Camp(Location start, int ready) {}
    private final Map<Player, Camp> campers = new HashMap<>();
    private final BackpacksPlugin plugin;

    SleepingBags(BackpacksPlugin plugin) {
        this.plugin = plugin;
    }

    private static boolean night(World world) {
        long time = world.getTime();
        return world.isBedWorks() && !world.isFixedTime() && Boolean.TRUE.equals(world.getGameRuleValue(GameRules.ADVANCE_TIME))
                && time >= 12542 && time < 23460;
    }

    private boolean safe(Player p) {
        int range = plugin.config().sleepMonsterRange();
        return p.isOnGround() && !p.isInsideVehicle() && !p.isInWater() && !p.isFlying() && !p.isDead()
                && p.getWorld().getNearbyEntitiesByType(Monster.class, p.getLocation(), range, Math.min(range, 5), range).isEmpty();
    }

    void enter(Player p) {
        if (!night(p.getWorld()) || !safe(p) || p.hasFixedPose() || p.isSleeping() || p.isSleepingIgnored()) {
            p.sendMessage("夜里找一处远离怪物的安全平地再铺睡袋");
            return;
        }
        campers.put(p, new Camp(p.getLocation(), Bukkit.getCurrentTick() + plugin.config().sleepTicks()));
        p.setPose(Pose.SLEEPING, true);
        p.sendMessage("已铺开睡袋，潜行或移动起身");
    }

    private void leave(Player p) {
        if (campers.remove(p) != null && p.getPose() == Pose.SLEEPING) p.unsetFixedPose();
    }

    void tick() {
        if (campers.isEmpty()) return;
        Map<World, List<Player>> ready = new HashMap<>();
        for (Player p : List.copyOf(campers.keySet())) {
            Camp camp = campers.get(p);
            if (!p.isOnline() || camp.start.getWorld() != p.getWorld() || !night(p.getWorld()) || !safe(p)
                    || RaidGuard.inRaid(p) || camp.start.distanceSquared(p.getLocation()) > 0.25) {
                leave(p);
            } else if (Bukkit.getCurrentTick() - camp.ready >= 0) {
                ready.computeIfAbsent(p.getWorld(), ignored -> new ArrayList<>()).add(p);
            }
        }
        ready.forEach((world, resting) -> {
            var players = world.getPlayers().stream().filter(p -> !p.isSleepingIgnored() && p.getGameMode() != GameMode.SPECTATOR).toList();
            int percent = world.getGameRuleValue(GameRules.PLAYERS_SLEEPING_PERCENTAGE);
            long asleep = players.stream().filter(p -> p.isDeeplySleeping() || resting.contains(p)).count();
            if (asleep < Math.max(1, Math.ceil(players.size() * percent / 100.0))) return;
            var event = new TimeSkipEvent(world, ClockTimeSkipEvent.SkipReason.NIGHT_SKIP, 24000 - world.getTime());
            if (event.callEvent() && event.getSkipAmount() > 0) {
                world.setTime((world.getTime() + event.getSkipAmount()) % 24000);
                for (Player p : resting) p.setStatistic(Statistic.TIME_SINCE_REST, 0);
            }
            resting.forEach(this::leave);
        });
    }

    @EventHandler public void quit(PlayerQuitEvent e) { leave(e.getPlayer()); }
    @EventHandler public void stand(PlayerToggleSneakEvent e) { leave(e.getPlayer()); }
    @EventHandler public void teleport(PlayerTeleportEvent e) { leave(e.getPlayer()); }
    @EventHandler(ignoreCancelled = true) public void hurt(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p) leave(p);
    }
    void stop() { List.copyOf(campers.keySet()).forEach(this::leave); }
}

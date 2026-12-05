package dev.sicilia.backpacks;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/**
 * 背包放在配饰栏背部槽时，把背包外观（档位与染色，不含内容）作为 ItemDisplay 挂在玩家背上。
 * 装饰品（HMCCosmetics 背部槽）优先：玩家选了背部装饰时隐藏背包模型，卸下后自动恢复。
 */
final class BackDisplay {

    private final BackpacksPlugin plugin;
    private final Map<UUID, ItemDisplay> shown = new HashMap<>();
    private HmccBack hmcc;

    private boolean enabled;
    private float scale;
    private float yOffset;
    private float zOffset;
    private float yaw;

    BackDisplay(BackpacksPlugin plugin) {
        this.plugin = plugin;
        reload();
        if (Bukkit.getPluginManager().isPluginEnabled("HMCCosmetics")) hmcc = new HmccBack();
        Bukkit.getScheduler().runTaskTimer(plugin, this::poll, 10L, 5L);
        Bukkit.getScheduler().runTaskTimer(plugin, this::follow, 10L, 1L);
    }

    void reload() {
        enabled = plugin.getConfig().getBoolean("back-display.enabled", true);
        scale = (float) plugin.getConfig().getDouble("back-display.scale", 1.0);
        yOffset = (float) plugin.getConfig().getDouble("back-display.y", -0.7);
        zOffset = (float) plugin.getConfig().getDouble("back-display.z", -0.36);
        yaw = (float) plugin.getConfig().getDouble("back-display.yaw", 180.0);
    }

    /** 每 5 tick 核对一次背栏内容与装饰品状态。 */
    private void poll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            try {
                update(player);
            } catch (RuntimeException error) {
                plugin.getLogger().warning("背部背包显示失败：" + player.getName() + "：" + error);
            }
        }
    }

    /** 每 tick 让模型跟随玩家身体朝向（不是视角，否则转头时背包跟着转；乘客的位置由客户端跟随玩家）。 */
    private void follow() {
        for (Map.Entry<UUID, ItemDisplay> entry : shown.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            ItemDisplay display = entry.getValue();
            if (player == null || !display.isValid()) continue;
            display.setRotation(player.getBodyYaw(), 0f);
            if (display.getVehicle() != player) player.addPassenger(display);
        }
    }

    /** 背栏变化后立即刷新。 */
    void refresh(Player player) {
        if (!player.isOnline()) return;
        hide(player);
        update(player);
    }

    /** 从磁盘重读配置并重建所有在线玩家的显示（调整位置后用 /backpack display 生效）。 */
    void redrawAll() {
        plugin.reloadConfig();
        reload();
        for (Player player : Bukkit.getOnlinePlayers()) refresh(player);
    }

    void forget(Player player) {
        hide(player);
    }

    void shutdown() {
        for (Player player : Bukkit.getOnlinePlayers()) hide(player);
        shown.clear();
    }

    private void update(Player player) {
        ItemStack bag = bagOnBack(player);
        if (bag == null || !shouldShow(player)) {
            hide(player);
            return;
        }
        ItemDisplay display = shown.get(player.getUniqueId());
        if (display != null && (!display.isValid()
                || display.getWorld() != player.getWorld()
                || display.getLocation().distanceSquared(player.getLocation()) > 64)) {
            hide(player);
            display = null;
        }
        boolean fresh = display == null;
        if (fresh) {
            display = player.getWorld().spawn(player.getLocation(), ItemDisplay.class, d -> {
                d.setPersistent(false);
                d.setInvulnerable(true);
                d.setGravity(false);
                d.setSilent(true);
                d.setBillboard(Display.Billboard.FIXED);
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
                d.setInterpolationDuration(2);
                d.setTeleportDuration(1);
            });
            shown.put(player.getUniqueId(), display);
        }
        ItemStack model = BagStore.displayCopy(bag);
        if (fresh || !model.isSimilar(display.getItemStack())) {
            display.setItemStack(model);
        }
        if (fresh) {
            display.setTransformation(new Transformation(
                    new Vector3f(0f, yOffset, zOffset),
                    new AxisAngle4f(0f, 0f, 1f, 0f),
                    new Vector3f(scale, scale, scale),
                    new AxisAngle4f((float) Math.toRadians(yaw), 0f, 1f, 0f)));
        }
        display.setRotation(player.getBodyYaw(), 0f);
        if (display.getVehicle() != player) {
            player.addPassenger(display);
        }
    }

    private void hide(Player player) {
        ItemDisplay display = shown.remove(player.getUniqueId());
        if (display == null) return;
        if (display.getVehicle() != null) display.eject();
        display.remove();
    }

    /** 背栏里的背包；副本/非主世界里返回 null。 */
    private ItemStack bagOnBack(Player player) {
        if (!enabled || !AccessoryBridge.available()) return null;
        if (!RaidGuard.worldAllowed(player, plugin.allowedWorlds())) return null;
        if (RaidGuard.inRaid(player)) return null;
        ItemStack bag = AccessoryBridge.equipped(player);
        return BagStore.tier(bag) > 0 ? bag : null;
    }

    /** 玩家自己的装饰品（HMCCosmetics 背部槽）优先于背包模型。 */
    private boolean shouldShow(Player player) {
        HmccBack hook = hmcc;
        if (hook == null) return true;
        try {
            return hook.emptyBackSlot(player);
        } catch (RuntimeException | LinkageError error) {
            hmcc = null;
            return true;
        }
    }
}

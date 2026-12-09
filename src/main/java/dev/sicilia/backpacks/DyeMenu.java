package dev.sicilia.backpacks;

import java.util.HashMap;
import java.util.Map;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * 背包染色入口：潜行右键手持背包或 /backpack dye，打开 LumaMenu 染色界面（布局 backpack-dye.yml，见 {@link DyeSessions}）。
 * 界面和提示都不显示颜色代码，色块只带颜色名。
 */
public final class DyeMenu implements Listener {
    /** 与 tools/dye_layout.py 的 PALETTE / NAMES 一一对应：16 种染料色，再加 8 个色相的浅、正、深三档。 */
    static final int[] PALETTE = {
            0xF9FFFE, 0xF9801D, 0xC74EBD, 0x3AB3DA, 0xFED83D, 0x80C71F, 0xF38BAA, 0x474F52,
            0x9D9D97, 0x169C9C, 0x8932B8, 0x3C44AA, 0x835432, 0x5E7C16, 0xB02E26, 0x1D1D21,
            0xFAA2A2, 0xFAC7A2, 0xFAE4A2, 0xCEFAA2, 0xA2FACE, 0xA2E4FA, 0xA2B8FA, 0xDDA2FA,
            0xE04F4F, 0xE08B4F, 0xE0BC4F, 0x97E04F, 0x4FE097, 0x4FBCE0, 0x4F73E0, 0xB04FE0,
            0x852121, 0x854B21, 0x856C21, 0x538521, 0x218553, 0x216C85, 0x213A85, 0x632185};
    static final String[] NAMES = {
            "白", "橙", "品红", "淡蓝", "黄", "黄绿", "粉红", "灰",
            "淡灰", "青", "紫", "蓝", "棕", "绿", "红", "黑",
            "浅红", "浅橙", "浅金", "浅草绿", "浅翠绿", "浅天蓝", "浅蓝", "浅紫",
            "红", "橙", "金", "草绿", "翠绿", "天蓝", "蓝", "紫",
            "深红", "深橙", "深金", "深草绿", "深翠绿", "深天蓝", "深蓝", "深紫"};

    private static final Map<String, Integer> NAMED = new HashMap<>();

    static {
        String[] english = {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
                "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"};
        for (int i = 0; i < english.length; i++) {
            NAMED.put(english[i], PALETTE[i]);
        }
    }

    private final BackpacksPlugin plugin;
    private DyeSessions sessions;

    public DyeMenu(BackpacksPlugin plugin) {
        this.plugin = plugin;
    }

    public void open(Player p, int bagSlot) {
        open(p, BackpackGui.Target.inventory(bagSlot));
    }

    public void open(Player p, BackpackGui.Target target) {
        if (BagStore.tierOf(bag(p, target)) == null) {
            p.sendMessage(Component.text("手持一个背包才能染色", NamedTextColor.RED));
            return;
        }
        DyeSessions menus = sessions();
        if (menus == null || !menus.open(p, target)) {
            p.sendMessage(Component.text("染色界面暂时打不开，请稍后再试", NamedTextColor.RED));
        }
    }

    public void closeAll() {
        if (sessions != null) {
            sessions.closeAll();
        }
    }

    /** LumaMenu 是软依赖：只在它启用时才加载用到其 API 的类。 */
    private DyeSessions sessions() {
        if (sessions == null && Bukkit.getPluginManager().isPluginEnabled("LumaMenu")) {
            try {
                sessions = new DyeSessions(plugin, this);
            } catch (RuntimeException | LinkageError error) {
                plugin.getLogger().log(Level.WARNING, "染色界面无法使用 LumaMenu", error);
            }
        }
        return sessions;
    }

    ItemStack bag(Player p, BackpackGui.Target target) {
        if (!target.accessory()) return p.getInventory().getItem(target.index());
        return AccessoryBridge.equipped(p, target.index());
    }

    void write(Player p, BackpackGui.Target target, ItemStack item) {
        if (!target.accessory()) {
            p.getInventory().setItem(target.index(), item);
            return;
        }
        AccessoryBridge.equip(p, target.index(), item);
        plugin.backDisplay().refresh(p);
    }

    /** LOW：先于配饰栏的潜行右键快捷装备认领这个手势，配饰栏看到 useItemInHand=DENY 就不再处理。 */
    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !e.getPlayer().isSneaking()) {
            return;
        }
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        ItemStack item = e.getItem();
        if (BagStore.tier(item) == 0) {
            return;
        }
        Player p = e.getPlayer();
        e.setCancelled(true);
        if (!RaidGuard.worldAllowed(p, plugin.allowedWorlds())) {
            p.sendMessage(Component.text("背包只能在主世界使用", NamedTextColor.RED));
            return;
        }
        if (RaidGuard.inRaid(p)) {
            p.sendMessage(Component.text("副本里不能整理随身背包", NamedTextColor.RED));
            return;
        }
        open(p, p.getInventory().getHeldItemSlot());
    }

    /** 自定义颜色：#RRGGBB、RRGGBB、R,G,B（0–255）或 16 种染料的英文名；格式不对返回 null。 */
    static Integer parse(String text) {
        if (text == null) {
            return null;
        }
        String s = text.trim();
        if (s.startsWith("#")) {
            s = s.substring(1);
        }
        Integer named = NAMED.get(s.toLowerCase().replace(' ', '_'));
        if (named != null) {
            return named;
        }
        String[] parts = s.split("[,，]");
        if (parts.length == 3) {
            int rgb = 0;
            for (String part : parts) {
                int v;
                try {
                    v = Integer.parseInt(part.trim());
                } catch (NumberFormatException ex) {
                    return null;
                }
                if (v < 0 || v > 255) {
                    return null;
                }
                rgb = (rgb << 8) | v;
            }
            return rgb;
        }
        if (s.length() == 6) {
            try {
                return Integer.parseInt(s, 16);
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        return null;
    }
}

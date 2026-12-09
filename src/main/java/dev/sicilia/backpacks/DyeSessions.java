package dev.sicilia.backpacks;

import dev.lumamenu.LumaMenuApi;
import dev.sicilia.backpacks.api.BackpackDyeEvent;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * LumaMenu 染色界面（布局 backpack-dye.yml，由 tools/dye_layout.py 生成）。左边是背包现在的样子，右边选部位、
 * 点色块直接染上；自定义颜色用布局里的输入框（菜单不关）。每次点击都重新核对背包还在原处，不在就关掉界面。
 */
final class DyeSessions {
    static final String PAGE = "backpack-dye";
    /** 与 tools/dye_layout.py 的版面一致：部位标签的 x、色块网格（8 列，步长 21，各行 y）。 */
    private static final int[] TAB_X = {233, 293, 353};
    private static final int COLUMNS = 8;
    private static final int STEP = 21;
    private static final double X0 = 293 - STEP * (COLUMNS - 1) / 2.0;
    private static final int[] ROWS_Y = {40, 61, 87, 108, 129};

    private static final class Session {
        final Player player;
        final BackpackGui.Target target;
        LumaMenuApi.Handle handle;
        int zone;
        String notice = "";
        Map<String, String> last = Map.of();

        Session(Player player, BackpackGui.Target target) {
            this.player = player;
            this.target = target;
        }
    }

    private final BackpacksPlugin plugin;
    private final DyeMenu menu;
    private final LumaMenuApi api;
    private final Map<UUID, Session> sessions = new HashMap<>();

    DyeSessions(BackpacksPlugin plugin, DyeMenu menu) {
        this.plugin = plugin;
        this.menu = menu;
        LumaMenuApi loaded = Bukkit.getServicesManager().load(LumaMenuApi.class);
        if (loaded == null) throw new IllegalStateException("LumaMenu 没有注册菜单 API");
        this.api = loaded;
    }

    boolean open(Player player, BackpackGui.Target target) {
        if (!api.pages().contains(PAGE)) return false;
        Session s = new Session(player, target);
        Session previous = sessions.put(player.getUniqueId(), s);
        if (previous != null && previous.handle != null && previous.handle.active()) previous.handle.close();
        try {
            s.last = values(s, BagStore.tierOf(menu.bag(player, target)), menu.bag(player, target));
            s.handle = api.open(plugin, player, PAGE, s.last, action -> action(s, action.value()),
                    closed -> sessions.remove(player.getUniqueId(), s));
            return true;
        } catch (RuntimeException error) {
            sessions.remove(player.getUniqueId(), s);
            plugin.getLogger().log(Level.WARNING, "染色界面打开失败：" + player.getName(), error);
            return false;
        }
    }

    void closeAll() {
        for (Session s : List.copyOf(sessions.values())) {
            if (s.handle != null && s.handle.active()) s.handle.close();
        }
        sessions.clear();
    }

    private boolean active(Session s) {
        return sessions.get(s.player.getUniqueId()) == s && s.handle != null && s.handle.active() && s.player.isOnline();
    }

    private void action(Session s, String action) {
        if (!active(s)) return;
        String[] parts = action.split(" ", 2);
        int arg = parts.length == 2 ? parse(parts[1]) : -1;
        if (bagGone(s)) return;
        switch (parts[0]) {
            case "zone" -> {
                if (arg >= 0 && arg < TAB_X.length && arg != s.zone) {
                    s.zone = arg;
                    s.notice = "";
                }
            }
            case "color" -> {
                if (arg >= 0 && arg < DyeMenu.PALETTE.length) {
                    paint(s, DyeMenu.PALETTE[arg]);
                    s.notice = zoneName(s) + "已染成" + DyeMenu.NAMES[arg];
                }
            }
            case "reset" -> {
                paint(s, BackpackColors.DEFAULT[s.zone]);
                s.notice = zoneName(s) + "已恢复原色";
            }
            case "reset-all" -> {
                ItemStack bag = menu.bag(s.player, s.target);
                Tier tier = BagStore.tierOf(bag);
                menu.write(s.player, s.target, BackpackColors.paint(bag, tier, BackpackColors.DEFAULT));
                Bukkit.getPluginManager().callEvent(new BackpackDyeEvent(s.player, tier.rows, -1));
                s.notice = "已全部恢复原色";
            }
            case "custom" -> {
                s.handle.openForm("custom", answers -> custom(s, answers.get("color")));
                return;
            }
            default -> {
                return;
            }
        }
        refresh(s);
    }

    private void custom(Session s, String text) {
        if (!active(s) || bagGone(s)) return;
        Integer rgb = DyeMenu.parse(text);
        if (rgb == null) {
            s.notice = "颜色格式不对，请重新输入";
        } else {
            paint(s, rgb);
            s.notice = zoneName(s) + "已换成自定义颜色";
        }
        refresh(s);
    }

    /** 背包不在打开界面时的位置（被移走、换成别的东西）就关掉界面，返回 true。 */
    private boolean bagGone(Session s) {
        if (BagStore.tierOf(menu.bag(s.player, s.target)) != null) return false;
        s.handle.close();
        s.player.sendMessage(Component.text("背包不在原处，染色已取消", NamedTextColor.RED));
        return true;
    }

    private void paint(Session s, int rgb) {
        ItemStack bag = menu.bag(s.player, s.target);
        Tier tier = BagStore.tierOf(bag);
        int[] colors = BackpackColors.read(bag);
        colors[s.zone] = rgb & 0xFFFFFF;
        menu.write(s.player, s.target, BackpackColors.paint(bag, tier, colors));
        Bukkit.getPluginManager().callEvent(new BackpackDyeEvent(s.player, tier.rows, s.zone));
    }

    private void refresh(Session s) {
        if (!active(s)) return;
        ItemStack bag = menu.bag(s.player, s.target);
        Map<String, String> next = values(s, BagStore.tierOf(bag), bag);
        if (next.equals(s.last)) return;
        try {
            s.handle.update(next);
            s.last = next;
        } catch (RuntimeException error) {
            plugin.getLogger().log(Level.WARNING, "染色界面刷新失败", error);
            s.handle.close();
        }
    }

    private static Map<String, String> values(Session s, Tier tier, ItemStack bag) {
        int[] colors = BackpackColors.read(bag);
        Map<String, String> v = new HashMap<>();
        v.put("tier-name", tier.name);
        v.put("bag-model", "minecraft:siciliaitems/backpacks/tier" + tier.rows);
        v.put("bag-tints", BackpackColors.hex(colors[0]) + "," + BackpackColors.hex(colors[1]) + ","
                + BackpackColors.hex(colors[2]));
        v.put("zone", Integer.toString(s.zone));
        v.put("zone-x", Integer.toString(TAB_X[s.zone]));
        v.put("zone-name", BackpackColors.ZONE_NAMES[s.zone]);
        int mark = -1;
        for (int i = 0; i < DyeMenu.PALETTE.length; i++) {
            if (DyeMenu.PALETTE[i] == colors[s.zone]) {
                mark = i;
                break;
            }
        }
        v.put("mark-on", Boolean.toString(mark >= 0));
        v.put("mark-x", mark >= 0 ? Double.toString(X0 + STEP * (mark % COLUMNS)) : "0");
        v.put("mark-y", mark >= 0 ? Integer.toString(ROWS_Y[mark / COLUMNS]) : "0");
        v.put("notice", s.notice);
        return v;
    }

    private static String zoneName(Session s) {
        return BackpackColors.ZONE_NAMES[s.zone];
    }

    private static int parse(String text) {
        try {
            return Integer.parseInt(text.strip());
        } catch (NumberFormatException error) {
            return -1;
        }
    }
}

package dev.sicilia.backpacks.api;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/** 染色界面把新颜色写回背包之后触发（选色块、自定义颜色、恢复原色都算），供任务、统计监听。 */
public final class BackpackDyeEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final int tier;
    private final int zone;

    public BackpackDyeEvent(Player player, int tier, int zone) {
        this.player = player;
        this.tier = tier;
        this.zone = zone;
    }

    public Player getPlayer() {
        return player;
    }

    /** 档位 1..6，与储物行数无关。 */
    public int getTier() {
        return tier;
    }

    /** 改的部位：0 主体、1 翻盖、2 织带；-1 为“全部恢复”。 */
    public int getZone() {
        return zone;
    }

    @NotNull @Override public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}

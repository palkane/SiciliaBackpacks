package dev.sicilia.backpacks.api;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/** 背包窗口真正打开之后触发（数据读不出、开窗被别的插件拦下时不触发），供任务、统计监听。 */
public final class BackpackOpenEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final int tier;
    private final boolean worn;

    public BackpackOpenEvent(Player player, int tier, boolean worn) {
        this.player = player;
        this.tier = tier;
        this.worn = worn;
    }

    public Player getPlayer() {
        return player;
    }

    /** 档位 1..6，与储物行数无关。 */
    public int getTier() {
        return tier;
    }

    /** 打开的是配饰栏背部格里的背包（不是手上或物品栏里的）。 */
    public boolean isWorn() {
        return worn;
    }

    @NotNull @Override public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}

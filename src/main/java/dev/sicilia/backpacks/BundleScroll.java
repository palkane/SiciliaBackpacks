package dev.sicilia.backpacks;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListener;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.component.builtin.item.BundleContents;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemTooltipDisplay;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientSelectBundleItem;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerOpenWindow;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetSlot;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowItems;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntConsumer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

final class BundleScroll implements PacketListener, AutoCloseable {
    private static final class Track {
        final IntConsumer scroll;
        final Map<Integer, Integer> selected = new ConcurrentHashMap<>();
        volatile int window = -1;

        Track(IntConsumer scroll) {
            this.scroll = scroll;
        }
    }

    private final Plugin plugin;
    private final Map<UUID, Track> active = new ConcurrentHashMap<>();
    private final PacketListenerCommon listener;

    BundleScroll(Plugin plugin) {
        this.plugin = plugin;
        listener = PacketEvents.getAPI().getEventManager().registerListener(this, PacketListenerPriority.HIGH);
    }

    void begin(Player player, IntConsumer scroll) {
        active.put(player.getUniqueId(), new Track(scroll));
    }

    void end(UUID player) {
        active.remove(player);
    }

    static boolean control(int raw) {
        return raw == BagWindow.UP || raw == BagWindow.DOWN;
    }

    private static ItemStack decorate(ItemStack stack) {
        if (stack == null || stack.getType() != ItemTypes.BUNDLE) return stack;
        ItemStack icon = stack.copy();
        icon.setComponent(ComponentTypes.BUNDLE_CONTENTS, new BundleContents(List.of(
                ItemStack.builder().type(ItemTypes.PAPER).build(),
                ItemStack.builder().type(ItemTypes.STONE).build(),
                ItemStack.builder().type(ItemTypes.COBBLESTONE).build())));
        icon.setComponent(ComponentTypes.TOOLTIP_DISPLAY,
                new ItemTooltipDisplay(false, Set.of(ComponentTypes.BUNDLE_CONTENTS)));
        return icon;
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        var type = event.getPacketType();
        if (event.isCancelled() || active.isEmpty() || (type != PacketType.Play.Server.OPEN_WINDOW
                && type != PacketType.Play.Server.WINDOW_ITEMS && type != PacketType.Play.Server.SET_SLOT)) return;
        Player player = event.getPlayer();
        Track track = player == null ? null : active.get(player.getUniqueId());
        if (track == null) return;
        if (type == PacketType.Play.Server.OPEN_WINDOW) {
            track.window = new WrapperPlayServerOpenWindow(event).getContainerId();
            track.selected.clear();
        } else if (type == PacketType.Play.Server.WINDOW_ITEMS) {
            var packet = new WrapperPlayServerWindowItems(event);
            if (track.window < 0 || track.window != packet.getWindowId() || packet.getItems().size() < 54) return;
            var items = new ArrayList<>(packet.getItems());
            for (int raw = BagWindow.UP; raw <= BagWindow.DOWN; raw++) items.set(raw, decorate(items.get(raw)));
            packet.setItems(items);
            track.selected.clear();
            event.markForReEncode(true);
        } else {
            var packet = new WrapperPlayServerSetSlot(event);
            if (track.window < 0 || track.window != packet.getWindowId() || !control(packet.getSlot())) return;
            packet.setItem(decorate(packet.getItem()));
            track.selected.remove(packet.getSlot());
            event.markForReEncode(true);
        }
    }

    static int direction(int last, int next) {
        if (next < 0 || next > 2 || next == last) return 0;
        if (last < 0) return next == 0 ? 1 : next == 2 ? -1 : 0;
        return (last + 1) % 3 == next ? 1 : -1;
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.isCancelled() || event.getPacketType() != PacketType.Play.Client.SELECT_BUNDLE_ITEM) return;
        Player player = event.getPlayer();
        Track track = player == null ? null : active.get(player.getUniqueId());
        if (track == null || track.window < 0) return;
        var packet = new WrapperPlayClientSelectBundleItem(event);
        int raw = packet.getSlotId();
        if (!control(raw)) return;
        event.setCancelled(true);
        int next = packet.getSelectedItemIndex();
        if (next == -1) track.selected.remove(raw);
        if (next < 0 || next > 2) return;
        Integer previous = track.selected.put(raw, next);
        int step = direction(previous == null ? -1 : previous, next);
        if (step == 0) return;
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (active.get(player.getUniqueId()) == track) track.scroll.accept(step);
        });
    }

    @Override
    public void close() {
        active.clear();
        PacketEvents.getAPI().getEventManager().unregisterListener(listener);
    }
}

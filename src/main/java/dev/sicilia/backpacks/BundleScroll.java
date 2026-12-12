package dev.sicilia.backpacks;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListener;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.component.builtin.item.BundleContents;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemModel;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemTooltipDisplay;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.resources.ResourceLocation;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientSelectBundleItem;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerOpenWindow;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetSlot;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTags;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowItems;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntConsumer;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.plugin.Plugin;

final class BundleScroll implements PacketListener, AutoCloseable {
    private static final class Track {
        final Player player;
        final Inventory inventory;
        final int first, size;
        final List<Integer> types;
        final IntConsumer scroll;
        final Map<Integer, Integer> selected = new ConcurrentHashMap<>();
        volatile int window = -1;
        volatile int state;
        volatile ItemStack cursor = ItemStack.EMPTY;
        org.bukkit.inventory.ItemStack previous;
        boolean scheduled, refresh;
        long clicked;

        Track(Player player, Inventory inventory, List<Integer> types, IntConsumer scroll, int offset) {
            this.player = player;
            this.inventory = inventory;
            first = offset;
            size = first == 0 ? inventory.getSize() : first + 36;
            this.types = types;
            this.scroll = scroll;
        }

        boolean cursorChanged(org.bukkit.inventory.ItemStack held) {
            return QuickMoves.empty(held) ? previous != null : previous == null || !held.isSimilar(previous);
        }

        boolean tracked(int raw) {
            return raw >= first && raw < size;
        }

        boolean storage(int raw) {
            return tracked(raw) && (first != 0 || raw >= BagWindow.FIRST);
        }
    }

    private final Plugin plugin;
    private final NativeScroll nativeScroll;
    private final ScrollTags tags = new ScrollTags();
    private final Map<UUID, Track> active = new ConcurrentHashMap<>();
    private final PacketListenerCommon listener;
    private final BundleContents probe = new BundleContents(List.of(
            ItemStack.builder().type(ItemTypes.PAPER).build(),
            ItemStack.builder().type(ItemTypes.STONE).build(),
            ItemStack.builder().type(ItemTypes.COBBLESTONE).build()));
    private final ItemModel air = new ItemModel(new ResourceLocation("minecraft", "air"));
    private final ItemTooltipDisplay invisible = new ItemTooltipDisplay(true, Set.of(ComponentTypes.BUNDLE_CONTENTS));
    private final ItemTooltipDisplay normal = new ItemTooltipDisplay(false, Set.of(ComponentTypes.BUNDLE_CONTENTS));

    BundleScroll(Plugin plugin) {
        this.plugin = plugin;
        nativeScroll = new NativeScroll(plugin);
        listener = PacketEvents.getAPI().getEventManager().registerListener(this, PacketListenerPriority.HIGH);
    }

    void begin(Player player, Inventory inventory, IntConsumer scroll) {
        begin(player, inventory, scroll, 0);
    }

    void begin(Player player, Inventory inventory, IntConsumer scroll, int offset) {
        if (nativeScroll.begin(player, inventory, scroll, offset)) return;
        var user = PacketEvents.getAPI().getPlayerManager().getUser(player);
        if (user == null) return;
        var track = new Track(player, inventory, tags.itemIds(user.getClientVersion()), scroll, offset);
        tags.send(player, true);
        active.put(player.getUniqueId(), track);
    }

    void opened(Player player) {
        nativeScroll.opened(player);
    }

    void invalidateTags() {
        tags.invalidate();
    }

    void end(UUID player) {
        nativeScroll.end(player);
        Track track = active.remove(player);
        if (track != null) tags.send(track.player, false);
    }

    static boolean control(int raw) {
        return raw == BagWindow.UP || raw == BagWindow.DOWN;
    }

    void afterClick(Player player, InventoryClickEvent event) {
        Track track = active.get(player.getUniqueId());
        if (track == null) return;
        int raw = event.getRawSlot();
        if (track.storage(raw)) {
            track.clicked |= 1L << raw;
            if (event.getAction() == org.bukkit.event.inventory.InventoryAction.PLACE_SOME) track.refresh = true;
        }
        if (track.scheduled && track.cursorChanged(event.getCursor())) track.refresh = true;
        scheduleSync(track);
    }

    void afterDrag(Player player) {
        Track track = active.get(player.getUniqueId());
        if (track == null) return;
        track.refresh = true;
        scheduleSync(track);
    }

    // An exact client-side prediction may suppress the server's slot update, including a newly emptied slot.
    private void scheduleSync(Track track) {
        if (track.scheduled) return;
        track.scheduled = true;
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            track.scheduled = false;
            Player player = track.player;
            if (active.get(player.getUniqueId()) != track || player.getOpenInventory().getTopInventory() != track.inventory) return;
            long clicked = track.clicked;
            track.clicked = 0;
            var held = player.getItemOnCursor();
            if (track.cursorChanged(held)) {
                track.previous = QuickMoves.empty(held) ? null : held.clone();
                track.refresh = true;
            }
            if (track.refresh) {
                track.refresh = false;
                player.updateInventory();
            } else if (track.window >= 0 && track.previous == null) {
                while (clicked != 0) {
                    int slot = Long.numberOfTrailingZeros(clicked);
                    clicked &= clicked - 1;
                    if (QuickMoves.empty(player.getOpenInventory().getItem(slot))) {
                        PacketEvents.getAPI().getPlayerManager().sendPacket(player,
                                new WrapperPlayServerSetSlot(track.window, track.state, slot, ItemStack.EMPTY));
                    }
                }
            }
        });
    }

    static boolean dragTarget(ItemStack stack, ItemStack cursor) {
        if (cursor == null || cursor.isEmpty()) return false;
        return stack == null || stack.isEmpty() || (stack.getAmount() < stack.getMaxStackSize()
                && ItemStack.isSameItemSameComponents(stack, cursor));
    }

    ItemStack decorate(ItemStack stack, PacketWrapper<?> packet) {
        if (stack == null || stack.isEmpty()) {
            return ItemStack.builder().type(ItemTypes.PAPER).amount(1).wrapper(packet)
                    .component(ComponentTypes.ITEM_MODEL, air).component(ComponentTypes.BUNDLE_CONTENTS, probe)
                    .component(ComponentTypes.TOOLTIP_DISPLAY, invisible).build();
        }
        ItemStack icon = stack.hasComponent(ComponentTypes.BUNDLE_CONTENTS) ? bundleIcon(stack) : stack.copy();
        icon.setComponent(ComponentTypes.BUNDLE_CONTENTS, probe);
        var display = stack.getComponentOr(ComponentTypes.TOOLTIP_DISPLAY, null);
        if (display == null || display.getHiddenComponents().isEmpty()) {
            icon.setComponent(ComponentTypes.TOOLTIP_DISPLAY, display != null && display.isHideTooltip() ? invisible : normal);
        } else {
            var hidden = new HashSet<>(display.getHiddenComponents());
            hidden.add(ComponentTypes.BUNDLE_CONTENTS);
            icon.setComponent(ComponentTypes.TOOLTIP_DISPLAY, new ItemTooltipDisplay(display.isHideTooltip(), hidden));
        }
        return icon;
    }

    // A real BundleItem would predict extraction of a probe on right-click and draw a false capacity bar.
    private static ItemStack bundleIcon(ItemStack stack) {
        var icon = ItemStack.builder().type(ItemTypes.PAPER).amount(stack.getAmount())
                .version(stack.getVersion()).registryHolder(stack.getRegistryHolder()).build();
        icon.getComponents().getPatches().putAll(stack.getComponents().getPatches());
        icon.setComponent(ComponentTypes.ITEM_MODEL, stack.getComponentOr(ComponentTypes.ITEM_MODEL,
                new ItemModel(stack.getType().getName())));
        stack.getComponent(ComponentTypes.ITEM_NAME).ifPresent(name -> icon.setComponent(ComponentTypes.ITEM_NAME, name));
        icon.setComponent(ComponentTypes.MAX_STACK_SIZE, stack.getMaxStackSize());
        return icon;
    }

    private ItemStack project(Track track, int raw, ItemStack item, PacketWrapper<?> packet) {
        var icon = track.storage(raw) && dragTarget(item, track.cursor) ? item : decorate(item, packet);
        if (icon == item) track.selected.remove(raw);
        else track.selected.put(raw, -1);
        return icon;
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        var type = event.getPacketType();
        if (event.isCancelled() || active.isEmpty() || (type != PacketType.Play.Server.OPEN_WINDOW
                && type != PacketType.Play.Server.WINDOW_ITEMS && type != PacketType.Play.Server.SET_SLOT
                && type != PacketType.Play.Server.TAGS)) return;
        Player player = event.getPlayer();
        Track track = player == null ? null : active.get(player.getUniqueId());
        if (track == null) return;
        if (type == PacketType.Play.Server.TAGS) {
            var packet = new WrapperPlayServerTags(event);
            if (!packet.getTagMap().containsKey(ScrollTags.ITEMS)) return;
            packet.setTagMap(ScrollTags.expand(packet.getTagMap(), track.types));
            event.markForReEncode(true);
        } else if (type == PacketType.Play.Server.OPEN_WINDOW) {
            if (track.window == -1) track.window = new WrapperPlayServerOpenWindow(event).getContainerId();
        } else if (type == PacketType.Play.Server.WINDOW_ITEMS) {
            var packet = new WrapperPlayServerWindowItems(event);
            if (track.window < 0 || track.window != packet.getWindowId() || packet.getItems().size() < track.size) return;
            track.state = packet.getStateId();
            track.cursor = packet.getCarriedItem().orElse(ItemStack.EMPTY);
            var items = new ArrayList<>(packet.getItems());
            for (int raw = track.first; raw < track.size; raw++) items.set(raw, project(track, raw, items.get(raw), packet));
            packet.setItems(items);
            event.markForReEncode(true);
        } else {
            var packet = new WrapperPlayServerSetSlot(event);
            if (track.window < 0 || track.window != packet.getWindowId()) return;
            track.state = packet.getStateId();
            int raw = packet.getSlot();
            if (!track.tracked(raw)) return;
            var icon = project(track, raw, packet.getItem(), packet);
            if (icon == packet.getItem()) return;
            packet.setItem(icon);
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
        if (!track.tracked(raw)) return;
        int next = packet.getSelectedItemIndex();
        if (next < -1 || next > 2) return;
        Integer previous = track.selected.replace(raw, next);
        if (previous == null) return;
        event.setCancelled(true);
        int step = direction(previous, next);
        if (step == 0) return;
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (active.get(player.getUniqueId()) == track) track.scroll.accept(step);
        });
    }

    @Override
    public void close() {
        active.keySet().forEach(this::end);
        nativeScroll.close();
        PacketEvents.getAPI().getEventManager().unregisterListener(listener);
    }
}

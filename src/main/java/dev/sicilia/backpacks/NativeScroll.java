package dev.sicilia.backpacks;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPluginMessage;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntConsumer;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.messaging.PluginMessageListener;

final class NativeScroll implements PluginMessageListener, Listener, AutoCloseable {
    private static final String INPUT = "lumamenu:wheel_v1", RANGE = "lumamenu:scroll_v1";
    private static final int LENGTH = 4 * Integer.BYTES;
    private final Plugin plugin;
    private final Map<UUID, Client> clients = new HashMap<>();
    private int serial;

    private static final class Client {
        final Player player;
        Inventory inventory;
        IntConsumer scroll;
        int window, serial, first, end, tick, steps;

        Client(Player player) { this.player = player; }
    }

    NativeScroll(Plugin plugin) {
        this.plugin = plugin;
        Bukkit.getMessenger().registerIncomingPluginChannel(plugin, INPUT, this);
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    boolean begin(Player player, Inventory inventory, IntConsumer scroll, int offset) {
        Client client = clients.get(player.getUniqueId());
        if (client == null || client.player != player) return false;
        client.inventory = inventory;
        client.scroll = scroll;
        client.first = offset;
        client.end = offset == 0 ? inventory.getSize() : offset + 36;
        client.window = 0;
        return true;
    }

    void opened(Player player) {
        Client client = clients.get(player.getUniqueId());
        if (client == null || client.player != player || client.inventory != player.getOpenInventory().getTopInventory()) return;
        client.window = ((CraftPlayer) player).getHandle().containerMenu.containerId;
        if (++serial == 0) serial++;
        client.serial = serial;
        byte[] data = ByteBuffer.allocate(LENGTH).putInt(client.window).putInt(serial)
                .putInt(client.first).putInt(client.end).array();
        PacketEvents.getAPI().getPlayerManager().sendPacket(player, new WrapperPlayServerPluginMessage(RANGE, data));
    }

    void end(UUID id) {
        Client client = clients.get(id);
        if (client == null) return;
        client.window = 0;
        client.scroll = null;
        client.inventory = null;
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] data) {
        if (!INPUT.equals(channel) || data.length != LENGTH || !player.isOnline()) return;
        var buf = ByteBuffer.wrap(data);
        int window = buf.getInt(), token = buf.getInt(), slot = buf.getInt(), step = buf.getInt();
        UUID id = player.getUniqueId();
        if ((window | token | slot | step) == 0) {
            clients.computeIfAbsent(id, ignored -> new Client(player));
            return;
        }
        Client client = clients.get(id);
        if (client == null || client.player != player || window <= 0 || window != client.window || token != client.serial
                || slot < client.first || slot >= client.end || (step != -1 && step != 1)
                || ((CraftPlayer) player).getHandle().containerMenu.containerId != window
                || player.getOpenInventory().getTopInventory() != client.inventory) return;
        int tick = Bukkit.getCurrentTick();
        if (client.tick != tick) {
            client.tick = tick;
            client.steps = 0;
        }
        if (client.steps >= 4) return;
        client.steps++;
        client.scroll.accept(step);
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        clients.remove(event.getPlayer().getUniqueId());
    }

    @Override
    public void close() {
        HandlerList.unregisterAll(this);
        Bukkit.getMessenger().unregisterIncomingPluginChannel(plugin, INPUT, this);
        clients.clear();
    }
}

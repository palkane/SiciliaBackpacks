package dev.sicilia.backpacks;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.item.type.ItemTypes;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.resources.ResourceLocation;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTags;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTags.Tag;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

final class ScrollTags {
    static final ResourceLocation ITEMS = new ResourceLocation("minecraft", "item");
    private static final ResourceLocation BUNDLES = new ResourceLocation("minecraft", "bundles");
    private final Map<ClientVersion, List<Tag>> originals = new EnumMap<>(ClientVersion.class);
    private final Map<ClientVersion, List<Integer>> types = new EnumMap<>(ClientVersion.class);

    void invalidate() {
        originals.clear();
    }

    List<Integer> itemIds(ClientVersion version) {
        return types.computeIfAbsent(version, v -> ItemTypes.values().stream()
                .filter(item -> item != ItemTypes.AIR).map(item -> item.getId(v))
                .filter(id -> id > 0).distinct().toList());
    }

    private static List<Tag> snapshot(ClientVersion version) {
        List<Tag> all = new ArrayList<>();
        for (var tag : Bukkit.getTags("items", Material.class)) {
            List<Integer> ids = new ArrayList<>();
            for (Material material : tag.getValues()) {
                var type = ItemTypes.getByName(material.getKey().toString());
                if (type != null && type.getId(version) >= 0) ids.add(type.getId(version));
            }
            all.add(new Tag(tag.getKey().toString(), ids));
        }
        return all;
    }

    static Map<ResourceLocation, List<Tag>> expand(Map<ResourceLocation, List<Tag>> source, List<Integer> ids) {
        var result = new HashMap<>(source);
        var tags = new ArrayList<>(source.get(ITEMS));
        tags.removeIf(tag -> BUNDLES.equals(tag.getKey()));
        tags.add(new Tag(BUNDLES, ids));
        result.put(ITEMS, tags);
        return result;
    }

    void send(Player player, boolean enable) {
        var user = PacketEvents.getAPI().getPlayerManager().getUser(player);
        if (user == null || !player.isOnline()) return;
        var version = user.getClientVersion();
        var tags = Map.of(ITEMS, originals.computeIfAbsent(version, ScrollTags::snapshot));
        user.sendPacketSilently(new WrapperPlayServerTags(enable ? expand(tags, itemIds(version)) : tags));
    }
}

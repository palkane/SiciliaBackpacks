package dev.sicilia.backpacks;

import de.tr7zw.nbtapi.NBT;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

public final class BackpackCommand implements CommandExecutor {
    private final BackpacksPlugin plugin;

    public BackpackCommand(BackpacksPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command cmd,
                             @NotNull String label, @NotNull String[] args) {
        if (args.length == 1 && (args[0].equalsIgnoreCase("reload") || args[0].equalsIgnoreCase("status"))) {
            if (!sender.hasPermission("siciliabackpacks.admin")) {
                sender.sendMessage(Component.text("无权限", NamedTextColor.RED));
                return true;
            }
            try {
                if (args[0].equalsIgnoreCase("reload")) plugin.reload();
                sender.sendMessage("SiciliaBackpacks 当前 config.yml：" + plugin.config());
            } catch (RuntimeException refused) {
                sender.sendMessage("SiciliaBackpacks 保留原配置，" + refused.getMessage());
            }
            return true;
        }

        if (args.length >= 2 && args[0].equalsIgnoreCase("give")) {
            if (!sender.hasPermission("siciliabackpacks.admin")) {
                sender.sendMessage(Component.text("无权限", NamedTextColor.RED));
                return true;
            }
            int tier;
            try {
                tier = Integer.parseInt(args[1]);
            } catch (NumberFormatException ex) {
                sender.sendMessage(Component.text("档位须为 1-6 的数字", NamedTextColor.RED));
                return true;
            }
            Tier t = Tier.of(tier);
            if (t == null) {
                sender.sendMessage(Component.text("无效档位，请输入 1-6", NamedTextColor.RED));
                return true;
            }
            Player target;
            if (args.length >= 3) {
                target = Bukkit.getPlayerExact(args[2]);
                if (target == null) {
                    sender.sendMessage(Component.text("玩家不在线", NamedTextColor.RED));
                    return true;
                }
            } else if (sender instanceof Player p) {
                target = p;
            } else {
                sender.sendMessage(Component.text("控制台须指定玩家名", NamedTextColor.RED));
                return true;
            }
            ItemStack bag = makeBag(t);
            java.util.HashMap<Integer, ItemStack> leftover = target.getInventory().addItem(bag);
            if (!leftover.isEmpty()) {
                target.getWorld().dropItemNaturally(target.getLocation(), leftover.get(0));
            }
            sender.sendMessage(Component.text("已发放 " + t.name + " 给 " + target.getName(), NamedTextColor.GREEN));
            return true;
        }

        if (args.length >= 1 && (args[0].equalsIgnoreCase("dye") || args[0].equalsIgnoreCase("染色"))) {
            if (!(sender instanceof Player p)) {
                sender.sendMessage(Component.text("仅玩家可用", NamedTextColor.RED));
                return true;
            }
            List<String> allowedDye = plugin.allowedWorlds();
            if (!RaidGuard.worldAllowed(p, allowedDye)) {
                p.sendMessage(Component.text("背包只能在主世界使用", NamedTextColor.RED));
                return true;
            }
            if (RaidGuard.inRaid(p)) {
                p.sendMessage(Component.text("副本里不能整理随身背包", NamedTextColor.RED));
                return true;
            }
            int dyeSlot = p.getInventory().getHeldItemSlot();
            if (BagStore.tier(p.getInventory().getItem(dyeSlot)) > 0) {
                plugin.dyeMenu().open(p, dyeSlot);
                return true;
            }
            if (AccessoryBridge.available()) {
                int index = AccessoryBridge.index(p);
                if (index >= 0 && BagStore.tier(AccessoryBridge.equipped(p, index)) > 0) {
                    plugin.dyeMenu().open(p, BackpackGui.Target.accessory(index));
                    return true;
                }
            }
            p.sendMessage(Component.text("手持一个背包或把它放进背部槽才能染色", NamedTextColor.RED));
            return true;
        }

        if (args.length >= 1 && args[0].equalsIgnoreCase("open")) {
            if (!(sender instanceof Player p)) {
                sender.sendMessage(Component.text("仅玩家可用", NamedTextColor.RED));
                return true;
            }
            List<String> allowed = plugin.allowedWorlds();
            if (!RaidGuard.worldAllowed(p, allowed)) {
                p.sendMessage(Component.text("背包只能在主世界使用", NamedTextColor.RED));
                return true;
            }
            if (RaidGuard.inRaid(p)) {
                p.sendMessage(Component.text("副本里不能打开随身背包", NamedTextColor.RED));
                return true;
            }
            int slot = p.getInventory().getHeldItemSlot();
            ItemStack held = p.getInventory().getItem(slot);
            if (held != null && BagStore.tier(held) > 0) {
                plugin.gui().open(p, slot);
                return true;
            }
            if (plugin.gui().openAccessory(p)) {
                return true;
            }
            p.sendMessage(Component.text("手持一个背包或把它放进背部槽才能用此命令", NamedTextColor.RED));
            return true;
        }

        sender.sendMessage(Component.text("用法: /backpack give <1-6> [玩家] | open | dye | reload | status", NamedTextColor.YELLOW));
        return true;
    }

    /** 与配方产出同一份 CraftEngine 物品定义（含 max_stack_size 1）；CraftEngine 不可用时才手工构建。 */
    public static ItemStack makeBag(Tier tier) {
        ItemStack item = Bukkit.getPluginManager().isPluginEnabled("CraftEngine") ? CeItems.build(tier) : null;
        if (item == null) {
            item = new ItemStack(Material.CLOCK);
            ItemMeta meta = item.getItemMeta();
            meta.displayName(Component.text(tier.name, NamedTextColor.GOLD)
                    .decoration(TextDecoration.ITALIC, false));
            meta.setMaxStackSize(1);
            item.setItemMeta(meta);
            NBT.modify(item, n -> {
                n.setInteger(BagStore.T_TIER, tier.id);
            });
        }
        item = BackpackColors.paint(item, tier, BackpackColors.DEFAULT);
        return item;
    }

    /** 单独成类，没装 CraftEngine 时不加载其 API。 */
    private static final class CeItems {
        static ItemStack build(Tier tier) {
            var definition = net.momirealms.craftengine.bukkit.api.CraftEngineItems
                    .byId("siciliaitems:backpack_tier" + tier.id);
            return definition == null ? null : definition.buildBukkitItem();
        }
    }
}

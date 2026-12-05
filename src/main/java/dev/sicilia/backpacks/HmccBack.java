package dev.sicilia.backpacks;

import com.hibiscusmc.hmccosmetics.api.HMCCosmeticsAPI;
import com.hibiscusmc.hmccosmetics.cosmetic.Cosmetic;
import com.hibiscusmc.hmccosmetics.cosmetic.CosmeticSlot;
import com.hibiscusmc.hmccosmetics.cosmetic.types.CosmeticBackpackType;
import com.hibiscusmc.hmccosmetics.user.CosmeticUser;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * 借 HMCCosmetics 的背部装饰显示背上的背包：按玩家当前背包现建一个不注册的背部装饰，作为临时装饰挂上
 * （不存库、不进衣柜列表），卸下时恢复玩家自己的选择。只有检测到 HMCCosmetics 时才加载本类。
 */
final class HmccBack {

    static final String COSMETIC_ID = "sicilia_carried_backpack";

    /** 显示 {@code item}（背包外观副本）；为 null 时取下本插件挂上的背包。 */
    void show(Player player, ItemStack item) {
        CosmeticUser user = HMCCosmeticsAPI.getUser(player.getUniqueId());
        if (user == null || user.isInWardrobe()) return;
        Cosmetic current = user.getCosmetic(CosmeticSlot.BACKPACK);
        boolean temporary = user.hasTemporaryCosmetic(CosmeticSlot.BACKPACK);
        boolean ours = temporary && current != null && COSMETIC_ID.equals(current.getId());
        if (item == null) {
            if (ours) user.clearTemporaryCosmetic(CosmeticSlot.BACKPACK);
            return;
        }
        // 别的插件的临时背部装饰（废城出征背包）或玩家自己选的背部装饰优先
        if (temporary ? !ours : current != null) return;
        if (ours && item.equals(current.getItem())) return;
        user.setTemporaryCosmetic(new CosmeticBackpackType(COSMETIC_ID, item));
    }
}

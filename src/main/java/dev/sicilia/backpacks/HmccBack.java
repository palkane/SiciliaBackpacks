package dev.sicilia.backpacks;

import com.hibiscusmc.hmccosmetics.api.HMCCosmeticsAPI;
import com.hibiscusmc.hmccosmetics.cosmetic.CosmeticSlot;
import com.hibiscusmc.hmccosmetics.user.CosmeticUser;
import org.bukkit.entity.Player;

/** HMCCosmetics 背部槽查询；只有检测到 HMCCosmetics 时才加载本类。 */
final class HmccBack {

    /** 玩家背部槽没有自己的装饰品（也不在衣柜里）时返回 true。 */
    boolean emptyBackSlot(Player player) {
        CosmeticUser user = HMCCosmeticsAPI.getUser(player.getUniqueId());
        if (user == null) return true;
        if (user.isInWardrobe()) return false;
        if (user.hasTemporaryCosmetic(CosmeticSlot.BACKPACK)) return false;
        return user.getCosmetic(CosmeticSlot.BACKPACK) == null;
    }
}

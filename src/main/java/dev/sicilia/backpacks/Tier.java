package dev.sicilia.backpacks;

/** Six backpack tiers; tier number equals storage rows. */
public enum Tier {
    ONE(1, "布袋背包", "粗布缝的简易背包"),
    TWO(2, "帆布背包", "厚帆布与拉链缝制的背包"),
    THREE(3, "皮革背包", "皮革条加固的耐用背包"),
    FOUR(4, "登山背包", "尼龙布与支撑架的户外背包"),
    FIVE(5, "远征背包", "加固织带与金属锁扣的大型背包"),
    SIX(6, "远行背包", "钢板骨架的巨型货运背包");

    public final int rows;
    public final String name;
    public final String description;

    Tier(int rows, String name, String description) {
        this.rows = rows;
        this.name = name;
        this.description = description;
    }

    public int capacity() {
        return rows * 9;
    }

    public static Tier of(int rows) {
        for (Tier t : values()) {
            if (t.rows == rows) {
                return t;
            }
        }
        return null;
    }
}

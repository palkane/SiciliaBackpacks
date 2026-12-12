package dev.sicilia.backpacks;

public enum Tier {
    ONE(1, 27, 1, "布袋背包", "粗布缝的简易背包"),
    TWO(2, 45, 1, "帆布背包", "厚帆布与拉链缝制的背包"),
    THREE(3, 54, 2, "皮革背包", "皮革条加固的耐用背包"),
    FOUR(4, 81, 3, "登山背包", "尼龙布与支撑架的户外背包"),
    FIVE(5, 108, 5, "远征背包", "加固织带与金属锁扣的大型背包"),
    SIX(6, 120, 7, "远行背包", "钢板骨架的巨型货运背包");

    public final int id;
    private final int capacity;
    public final int upgradeSlots;
    public final String name;
    public final String description;

    Tier(int id, int capacity, int upgradeSlots, String name, String description) {
        this.id = id;
        this.capacity = capacity;
        this.upgradeSlots = upgradeSlots;
        this.name = name;
        this.description = description;
    }

    public int capacity() {
        return capacity;
    }

    public int storageRows() {
        return Math.ceilDiv(capacity, 9);
    }

    public int visibleRows() {
        return Math.min(5, storageRows());
    }

    public static Tier of(int id) {
        for (Tier t : values()) {
            if (t.id == id) return t;
        }
        return null;
    }
}

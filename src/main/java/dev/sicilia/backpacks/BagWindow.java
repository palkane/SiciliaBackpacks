package dev.sicilia.backpacks;

import java.util.List;
import java.util.function.IntFunction;

final class BagWindow<T> {
    static final int UP = 7, DOWN = 8, FIRST = 9;
    final Tier tier;
    final List<T> contents;
    private int row;

    BagWindow(Tier tier, List<T> contents) {
        if (contents.size() != tier.capacity()) throw new IllegalArgumentException("背包格数不符");
        this.tier = tier;
        this.contents = contents;
    }

    int size() {
        return FIRST + tier.visibleRows() * 9;
    }

    boolean scrollable() {
        return tier.storageRows() > tier.visibleRows();
    }

    int index(int raw) {
        int index = row * 9 + raw - FIRST;
        return raw >= FIRST && raw < size() && index < contents.size() ? index : -1;
    }

    int raw(int index) {
        int raw = FIRST + index - row * 9;
        return raw >= FIRST && raw < size() && index < contents.size() ? raw : -1;
    }

    void capture(IntFunction<T> readSlot) {
        for (int raw = FIRST; raw < size(); raw++) {
            int index = index(raw);
            if (index >= 0) contents.set(index, readSlot.apply(raw));
        }
    }

    boolean scroll(int direction, IntFunction<T> readSlot) {
        int next = Math.clamp(row + direction, 0, tier.storageRows() - tier.visibleRows());
        if (next == row) return false;
        capture(readSlot);
        row = next;
        return true;
    }

    String range() {
        return (row * 9 + 1) + "–" + Math.min(contents.size(), (row + tier.visibleRows()) * 9)
                + " / " + contents.size();
    }
}

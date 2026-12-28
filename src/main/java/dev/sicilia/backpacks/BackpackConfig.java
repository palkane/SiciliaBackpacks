package dev.sicilia.backpacks;

import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;

/** config.yml. An open window keeps the instance it was opened with, so a reload only changes the next opening. */
record BackpackConfig(List<String> allowedWorlds, int maxBookBytes, int doubleTapMs, boolean raidGuard,
                      boolean backDisplay, boolean texturedWindow,
                      int magnetRadius, double magnetPull, int magnetItems, int magnetThrowTicks,
                      int feedLevel, int xpStep, int xpCapacity, int tankBuckets, int sleepTicks, int sleepMonsterRange) {

    static BackpackConfig read(Path file, InputStream bundled) {
        return StrictConfig.read(file, bundled, Set.of(), Set.of(), BackpackConfig::load);
    }

    static BackpackConfig load(ConfigurationSection config) {
        return new BackpackConfig(
                List.copyOf(config.getStringList("allowed-worlds")),
                StrictConfig.integer(config, "max-book-bytes", 8192, 256, 1_048_576),
                StrictConfig.integer(config, "double-tap-ms", 350, 100, 2000),
                config.getBoolean("raid-guard", true),
                config.getBoolean("back-display.enabled", true),
                config.getBoolean("textured-window", true),
                StrictConfig.integer(config, "modules.magnet.radius", 3, 1, 10),
                StrictConfig.number(config, "modules.magnet.pull-speed", 0.45, 0.05, 2),
                StrictConfig.integer(config, "modules.magnet.items-per-pulse", 16, 1, 64),
                StrictConfig.integer(config, "modules.magnet.thrown-delay-ticks", 80, 0, 1200),
                StrictConfig.integer(config, "modules.feed.food-level", 10, 0, 11),
                StrictConfig.integer(config, "modules.xp.step", 100, 1, 10_000),
                StrictConfig.integer(config, "modules.xp.capacity", UpgradeInventory.MAX_XP, 1, UpgradeInventory.MAX_XP),
                StrictConfig.integer(config, "modules.tank.buckets", 16, 1, 1024),
                StrictConfig.integer(config, "modules.sleep.rest-ticks", 100, 20, 1200),
                StrictConfig.integer(config, "modules.sleep.monster-range", 8, 0, 32));
    }
}

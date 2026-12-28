package dev.sicilia.backpacks;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.representer.Representer;

/**
 * Reads a YAML file against the one bundled in the jar: only its keys, with the same value types; a missing key takes
 * the bundled value. Every refusal names the file, the key and the reason, and nothing is applied.
 */
final class StrictConfig {
    private StrictConfig() {}

    /**
     * @param open    sections with free keys, whose values must look like the bundled ones (text when there are none)
     * @param ignored paths of retired keys that old files may still carry
     */
    static <T> T read(Path file, InputStream bundled, Set<String> open, Set<String> ignored,
                      Function<YamlConfiguration, T> parse) {
        try (var template = new InputStreamReader(bundled, StandardCharsets.UTF_8); var input = Files.newBufferedReader(file)) {
            var config = new YamlConfiguration();
            copy(yaml().load(input), (Map<?, ?>) yaml().load(template), config, "", open, ignored, true);
            return parse.apply(config);
        } catch (NoSuchFileException e) {
            throw new IllegalArgumentException(file.getFileName() + "：文件不存在", e);
        } catch (IOException | RuntimeException e) {
            throw new IllegalArgumentException(file.getFileName() + "：" + e.getMessage(), e);
        }
    }

    static double number(ConfigurationSection config, String path, double fallback, double min, double max) {
        double value = config.getDouble(path, fallback);
        if (!Double.isFinite(value) || value < min || value > max)
            throw new IllegalArgumentException(path + " 需要数字，范围 " + min + ".." + max + "，现在是 " + config.get(path));
        return value;
    }

    static int integer(ConfigurationSection config, String path, int fallback, int min, int max) {
        Object raw = config.get(path, fallback);
        if (!(raw instanceof Integer value) || value < min || value > max)
            throw new IllegalArgumentException(path + " 需要整数，范围 " + min + ".." + max + "，现在是 " + raw);
        return value;
    }

    private static Yaml yaml() {
        var options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        var constructor = new SafeConstructor(options) {
            @Override protected void flattenMapping(MappingNode node) {
                if (node.isMerged()) throw new IllegalArgumentException("禁止 YAML 合并键 <<");
                super.flattenMapping(node);
            }
        };
        var output = new DumperOptions();
        return new Yaml(constructor, new Representer(output), output, options);
    }

    private static void copy(Object raw, Map<?, ?> template, ConfigurationSection dest, String parent,
                             Set<String> open, Set<String> ignored, boolean fill) {
        if (!(raw instanceof Map<?, ?> map))
            throw new IllegalArgumentException((parent.isEmpty() ? "整份配置" : parent) + " 需要键值表");
        boolean free = open.contains(parent);
        for (var entry : map.entrySet()) {
            if (!(entry.getKey() instanceof String key) || key.isBlank() || key.contains("."))
                throw new IllegalArgumentException((parent.isEmpty() ? "" : parent + " 里的") + "键名无效：" + entry.getKey());
            String path = parent.isEmpty() ? key : parent + "." + key;
            if (ignored.contains(path)) continue;
            if (!free && !template.containsKey(key)) throw new IllegalArgumentException("未知配置项：" + path);
            Object expected = free ? sample(template) : template.get(key);
            if (expected instanceof Map<?, ?> section) {
                copy(entry.getValue(), section, dest.createSection(key), path, open, ignored, fill && !free);
            } else {
                String wanted = mismatch(entry.getValue(), expected);
                if (wanted != null) throw new IllegalArgumentException(path + " 需要" + wanted + "，现在是 " + entry.getValue());
                dest.set(key, entry.getValue());
            }
        }
        if (free || !fill) return;
        for (var entry : template.entrySet()) {
            if (map.containsKey(entry.getKey())) continue;
            if (entry.getValue() instanceof Map<?, ?> section) dest.createSection((String) entry.getKey(), section);
            else dest.set((String) entry.getKey(), entry.getValue());
        }
    }

    private static Object sample(Map<?, ?> template) {
        var merged = new LinkedHashMap<Object, Object>();
        for (Object value : template.values()) {
            if (!(value instanceof Map<?, ?> fields)) return value;
            fields.forEach(merged::putIfAbsent);
        }
        return merged.isEmpty() ? "" : merged;
    }

    private static String mismatch(Object value, Object expected) {
        return switch (expected) {
            case Boolean ignored -> value instanceof Boolean ? null : " true 或 false";
            case Number ignored -> value instanceof Number n && Double.isFinite(n.doubleValue()) ? null : "数字";
            case List<?> items -> {
                Object item = items.isEmpty() ? "" : items.getFirst();
                yield value instanceof List<?> list && list.stream().allMatch(v -> mismatch(v, item) == null)
                        ? null : item instanceof Number ? "数字列表" : "文本列表";
            }
            default -> value instanceof String ? null : "文本";
        };
    }
}

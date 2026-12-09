#!/usr/bin/env python3
"""Generates the LumaMenu layout backpack-dye.yml for SiciliaBackpacks (DyeMenu.java).

Usage: dye_layout.py <layouts dir>

Left card: the dyed backpack as it looks now, its name and 全部恢复. Right card: the three zone tabs, the 16 dye
colours and 24 extra shades (8 hues x light/normal/dark), 自定义 (a form) and 恢复本部位. Colour codes are never shown
to the player; swatches only carry a colour name as hover text. PALETTE and NAMES must match DyeMenu.PALETTE / NAMES.
"""
import sys
from pathlib import Path

PAGE = "backpack-dye"
PALETTE = [
    0xF9FFFE, 0xF9801D, 0xC74EBD, 0x3AB3DA, 0xFED83D, 0x80C71F, 0xF38BAA, 0x474F52,
    0x9D9D97, 0x169C9C, 0x8932B8, 0x3C44AA, 0x835432, 0x5E7C16, 0xB02E26, 0x1D1D21,
    0xFAA2A2, 0xFAC7A2, 0xFAE4A2, 0xCEFAA2, 0xA2FACE, 0xA2E4FA, 0xA2B8FA, 0xDDA2FA,
    0xE04F4F, 0xE08B4F, 0xE0BC4F, 0x97E04F, 0x4FE097, 0x4FBCE0, 0x4F73E0, 0xB04FE0,
    0x852121, 0x854B21, 0x856C21, 0x538521, 0x218553, 0x216C85, 0x213A85, 0x632185,
]
HUES = ["红", "橙", "金", "草绿", "翠绿", "天蓝", "蓝", "紫"]
NAMES = ["白", "橙", "品红", "淡蓝", "黄", "黄绿", "粉红", "灰",
         "淡灰", "青", "紫", "蓝", "棕", "绿", "红", "黑"] \
    + ["浅" + h for h in HUES] + HUES + ["深" + h for h in HUES]
COLUMNS = 8
STEP = 21
SWATCH = 17
X0 = 293 - STEP * (COLUMNS - 1) / 2
ROWS_Y = [40, 61, 87, 108, 129]
TABS_X = [233, 293, 353]
ZONES = ["主体", "翻盖", "织带"]
PREVIEW = {"tier-name": "登山背包", "bag-model": "minecraft:siciliaitems/backpacks/tier4",
           "bag-tints": "#9C6134,#BB8350,#6F4B2D", "zone-x": "233", "zone-name": "主体", "zone": "0",
           "mark-on": "true", "mark-x": str(X0 + STEP * 4), "mark-y": "61", "notice": "主体已染成 棕"}


def q(text):
    return "'" + str(text).replace("'", "''") + "'"


def swatch(i):
    return X0 + STEP * (i % COLUMNS), ROWS_Y[i // COLUMNS]


def fmt(n):
    return str(int(n)) if float(n).is_integer() else str(n)


def main():
    assert len(PALETTE) == len(NAMES) == COLUMNS * len(ROWS_Y)
    out = []
    w = out.append
    w("format: 4")
    w(f"id: {PAGE}")
    w("# 由 plugin-workspace/SiciliaBackpacks/tools/dye_layout.py 生成，勿手改。data 全部由 SiciliaBackpacks 传入。")
    w("title: 背包染色")
    w("reach-up: 18")
    w("session:")
    w("  color: ''")
    keys = {"tier-name": "", "bag-model": "minecraft:air", "bag-tints": "", "zone-x": str(TABS_X[0]),
            "zone-name": ZONES[0], "zone": "0", "mark-on": "false", "mark-x": "0", "mark-y": "0", "notice": ""}
    w("data:")
    for key, fallback in keys.items():
        sample = PREVIEW.get(key)
        extra = f", preview: {q(sample)}" if sample is not None else ""
        w(f"  {key}: {{type: external, fallback: {q(fallback)}{extra}}}")
    w("forms:")
    w("  custom:")
    w("    title: 自定义颜色 · {zone-name}")
    w("    submit: 染色")
    w("    cancel: 返回")
    w("    fields:")
    w("      color: {label: '颜色代码（如 #4A90D9）或 R,G,B', initial: '', max-length: 16}")
    w("pages:")
    w(f"  {PAGE}:")
    w("    elements:")
    f = lambda line: w("      " + line)
    f("panel: {panel: theme, size: [336, 187], header: 24, at: [226, 71.5], layer: -1}")
    f("title: {text: '&l背包染色', color: '@title', align: left, wrap: 80, lines: 1, at: [104, -10]}")
    f("notice: {text: '{notice}', color: '@accent-text', align: right, wrap: 150, lines: 1, at: [285, -10]}")
    # Opened from the world (sneak + right click, /backpack dye): 返回 closes; Esc closes too.
    f("return: {button: 返回, look: theme, size: [26, 16], click: close, at: [377, -10], hint: 关闭染色界面}")

    f("look: {card: theme, size: [124, 156], at: [127, 83], layer: -0.5}")
    f("bag: {item: minecraft:paper, model: '{bag-model}', tints: '{bag-tints}', size: [72, 72], at: [127, 58], layer: 0.1}")
    f("tier: {text: '&l{tier-name}', color: '@text', wrap: 110, lines: 1, at: [127, 108]}")
    f("reset-all: {button: 全部恢复, look: theme, size: [64, 16], click: 'callback: reset-all', hint: 三个部位都恢复原来的皮革色, at: [127, 146]}")

    f("palette: {card: theme, size: [196, 156], at: [293, 83], layer: -0.5}")
    for z, x in enumerate(TABS_X):
        f(f"z{z}: {{tab: {ZONES[z]}, size: [56, 16], click: 'callback: zone {z}', hint: 给{ZONES[z]}染色, at: [{x}, 18]}}")
    f("zone-sel:")
    f("  at: ['{zone-x}', 18]")
    f("  group:")
    f("    tab: {tab: '{zone-name}', selected: true, size: [56, 16], passive: true, layer: 0.1}")
    for i, rgb in enumerate(PALETTE):
        x, y = swatch(i)
        f(f"s{i}: {{rect: '#{rgb:06X}', size: [{SWATCH}, {SWATCH}], at: [{fmt(x)}, {y}]}}")
        f(f"h{i}: {{text: ' ', size: [{SWATCH}, {SWATCH}], click: 'callback: color {i}', hint: {NAMES[i]}, at: [{fmt(x)}, {y}], layer: 0.2}}")
    f("mark:")
    f("  show-if: '{mark-on}'")
    f("  at: ['{mark-x}', '{mark-y}']")
    f("  group:")
    f(f"    frame: {{frame: '@accent', size: [{SWATCH + 4}, {SWATCH + 4}], thickness: 1, layer: 0.15}}")
    f("custom: {button: 自定义, look: theme, size: [60, 14], click: 'callback: custom', hint: 输入颜色代码, at: [255, 150]}")
    f("reset: {button: 恢复本部位, look: theme, size: [72, 14], click: 'callback: reset', hint: '{zone-name}恢复原来的皮革色', at: [331, 150]}")
    target = Path(sys.argv[1]) / f"{PAGE}.yml"
    target.write_text("\n".join(out) + "\n", encoding="utf-8")
    print(target)


if __name__ == "__main__":
    main()

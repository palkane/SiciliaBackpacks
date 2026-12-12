#!/usr/bin/env python3
"""Draws the backpack window backgrounds (CraftEngine font images under the container title).

Usage: backpack_gui.py <CraftEngine resources dir> [preview dir]

One set per tier (one control row above three or five storage rows). Every set is five full-window layers, drawn in this order by BackpackGui.title():
  base    untinted: player-inventory panel, all slot pockets
  body    grayscale, tinted with the bag's body colour: the pack sides and bottom
  flap    grayscale, tinted with the flap colour: the top flap the title sits on
  web     grayscale, tinted with the webbing colour: the two side compression straps
  detail  untinted: outline, stitching, buckles (tier metal), one buckle per tier on the flap

Geometry follows the vanilla chest screen (ContainerScreen, 26.3): window 176 x (114 + 18 rows), container slot frames
from (7, 17), inventory label at (8, height - 94), player slots from y = 18 rows + 30, hotbar from 18 rows + 88.
The title starts at (8, 6); a bitmap glyph's top is title y + 7 - ascent, so ascent 13 puts the image's top row on the
window's top edge. Every layer keeps a pixel in column 175 (alpha 1 where nothing is drawn) so each glyph advances
exactly 177 = 176 + 1; BackpackGui shifts back by that much between layers. Keep LAYER_ADVANCE in BackpackGui in step.
"""
import random
import sys
from pathlib import Path

from PIL import Image

W = 176
LAYERS = ("base", "body", "flap", "web", "detail")
ASCENT = 13
PACK = "siciliaitems"
FONT = "minecraft:siciliaitems/backpack_gui"
TEXTURE_DIR = "siciliaitems/font/backpack_gui"

OUTLINE = (36, 23, 14, 255)
PANEL = (201, 180, 140, 255)
PANEL_LIGHT = (234, 219, 184, 255)
PANEL_SHADE = (156, 132, 96, 255)
SLOT = (140, 122, 99, 255)
SLOT_DARK = (78, 65, 52, 255)
SLOT_LIGHT = (217, 200, 168, 255)
STITCH = (240, 223, 188, 210)
# The bag's own pockets are darker than the player's inventory: the inside of the bag, in the flap's shadow.
POCKET = (112, 94, 74, 255)
POCKET_DARK = (58, 47, 37, 255)
POCKET_LIGHT = (168, 148, 118, 255)
SHADOW = (20, 12, 6, 110)
# Buckle metal per tier, matching the buttons on the bag models (wood, copper, iron, gold, diamond, netherite).
METALS = [(154, 118, 80), (200, 129, 79), (192, 196, 204), (214, 201, 122), (143, 211, 207), (110, 90, 107)]


def height(rows):
    return 114 + 18 * rows


def shade(rgb, k):
    return tuple(max(0, min(255, round(c * k))) for c in rgb[:3]) + (255,)


def gray(v, a=255):
    v = max(0, min(255, round(v)))
    return (v, v, v, a)


def slot(img, x, y, fill=SLOT, dark=SLOT_DARK, light=SLOT_LIGHT):
    """An 18x18 pocket whose 16x16 inside holds the item drawn at (x + 1, y + 1)."""
    for i in range(18):
        for j in range(18):
            if i == 0 or j == 0:
                c = dark
            elif i == 17 or j == 17:
                c = light
            else:
                c = fill
            img.putpixel((x + i, y + j), c)
    img.putpixel((x + 17, y), fill)
    img.putpixel((x, y + 17), fill)


def draw(rows, tier):
    h = height(rows)
    pack_bottom = 18 * rows + 18  # outline row under the pack
    slots_bottom = 18 * rows + 16
    layers = {name: Image.new("RGBA", (W, h), (0, 0, 0, 0)) for name in LAYERS}
    base, body, flap, web, detail = (layers[n] for n in LAYERS)
    rnd = random.Random(1000 + rows)

    # Player inventory panel (untinted canvas) under the pack.
    top = pack_bottom + 1
    for x in range(W):
        for y in range(top, h):
            c = PANEL
            if x == 0 or x == W - 1 or y == h - 1:
                c = OUTLINE
            elif y == top:
                c = PANEL_SHADE
            elif x == 1 or y == top + 1:
                c = PANEL_LIGHT
            elif x == W - 2 or y == h - 2:
                c = PANEL_SHADE
            base.putpixel((x, y), c)
    for corner in ((0, h - 1), (W - 1, h - 1)):
        base.putpixel(corner, (0, 0, 0, 0))
    base.putpixel((1, h - 2), OUTLINE)
    base.putpixel((W - 2, h - 2), OUTLINE)
    for r in range(3):
        for col in range(9):
            slot(base, 7 + 18 * col, 18 * rows + 30 + 18 * r)
    for col in range(9):
        slot(base, 7 + 18 * col, 18 * rows + 88)
    # Bag pockets.
    slots = (1, 1, 2, 3, 5, 7)[tier - 1]
    metal = METALS[tier - 1]
    for x in range(7, 169):
        for y in range(17, 35):
            web.putpixel((x, y), gray(158 if y in (17, 34) else 212))
        if x % 4 < 2:
            detail.putpixel((x, 26), STITCH)
    for col in range(9):
        if col >= slots and (tier < 3 or col < 7):
            continue
        x = 7 + col * 18
        slot(detail, x, 17, POCKET_DARK, OUTLINE, shade(metal, 1.08))
        if col < slots:
            for i in range(3, 15, 3):
                for k in (3, 14):
                    detail.putpixel((x+i, 17+k), shade(metal, 0.86))
                    detail.putpixel((x+k, 17+i), shade(metal, 0.86))
            for d in range(-2, 3):
                detail.putpixel((x+9+d, 26), STITCH)
                detail.putpixel((x+9, 26+d), STITCH)
        else:
            for i in range(5):
                y = 20 + i if col == 7 else 28 - i
                for d in range(-i, i + 1):
                    detail.putpixel((x+9+d, y), PANEL_LIGHT)
            for y in range(21, 28):
                for d in (-1, 0, 1):
                    detail.putpixel((x+9+d, y), PANEL_LIGHT)
    for r in range(1, rows):
        for col in range(9):
            slot(base, 7 + 18 * col, 17 + 18 * r, POCKET, POCKET_DARK, POCKET_LIGHT)

    # Body: the sides beside the pockets and the strip under them, leather grain in grayscale.
    for y in range(16, pack_bottom):
        for x in list(range(0, 7)) + list(range(169, W)):
            v = 224 + rnd.randint(-9, 6)
            if x in (1, 170):
                v = 244
            elif x in (6, 174):
                v = 176
            body.putpixel((x, y), gray(v))
    for x in range(W):
        for y in (slots_bottom + 1,):
            v = 196 + rnd.randint(-6, 4)
            body.putpixel((x, y), gray(v))

    # Flap across the top, rounded top corners, lit along the top and darker at the lip.
    for y in range(0, 16):
        for x in range(W):
            if (y == 0 and (x < 2 or x > W - 3)) or (y == 1 and (x < 1 or x > W - 2)):
                continue
            v = 232 + rnd.randint(-7, 5)
            if y <= 1:
                v = 255
            elif y == 2:
                v = 246
            elif y >= 13:
                v = (214, 200, 186)[y - 13]
            flap.putpixel((x, y), gray(v))

    # Side compression straps over the body.
    for y in range(17, slots_bottom + 1):
        for x0 in (2, 171):
            for dx, v in ((0, 204), (1, 238), (2, 204)):
                vv = v - (14 if (y - 17) % 5 == 4 else 0)
                web.putpixel((x0 + dx, y), gray(vv))

    # Outline, flap lip, stitching.
    for x in range(2, W - 2):
        detail.putpixel((x, 0), OUTLINE)
    detail.putpixel((1, 1), OUTLINE)
    detail.putpixel((W - 2, 1), OUTLINE)
    for y in range(2, pack_bottom + 1):
        detail.putpixel((0, y), OUTLINE)
        detail.putpixel((W - 1, y), OUTLINE)
    for x in range(W):
        detail.putpixel((x, pack_bottom), OUTLINE)
    for x in range(1, W - 1):
        detail.putpixel((x, 16), OUTLINE)
    for x in range(4, W - 4):
        if (x // 2) % 2 == 0:
            detail.putpixel((x, 3), STITCH)
    # The flap's lip casts a shadow on the top row of pockets.
    for x in range(1, W - 1):
        detail.putpixel((x, 17), SHADOW)

    # Side buckles halfway down the straps.
    mid = 17 + 9 * rows - 2
    for x0 in (1, 170):
        buckle(detail, x0, mid, 5, 5, metal)
    # One buckle per tier on the flap, right-aligned (the title text sits on the left).
    # Each hangs on a short webbing tab (tinted like the side straps) running down over the flap's lip.
    for n in range(tier):
        x0 = W - 13 - 9 * n
        for y in range(4, 17):
            for dx, v in ((0, 196), (1, 236), (2, 236), (3, 236), (4, 196)):
                web.putpixel((x0 + dx, y), gray(v - (16 if y in (4, 16) else 0)))
        buckle(detail, x0 - 1, 7, 7, 7, metal)

    for img in layers.values():
        if img.getpixel((W - 1, 0))[3] == 0 and all(img.getpixel((W - 1, y))[3] == 0 for y in range(h)):
            img.putpixel((W - 1, 0), (0, 0, 0, 1))
    return layers


def buckle(img, x0, y0, w, hh, metal):
    light, dark, hole = shade(metal, 1.18), shade(metal, 0.62), OUTLINE
    for i in range(w):
        for j in range(hh):
            edge = i in (0, w - 1) or j in (0, hh - 1)
            if not edge and i in range(2, w - 2) and j in range(2, hh - 2):
                c = (0, 0, 0, 0)
            elif i == 0 or j == 0:
                c = light
            elif i == w - 1 or j == hh - 1:
                c = dark
            else:
                c = metal + (255,)
            img.putpixel((x0 + i, y0 + j), c)


def preview(layers, rows, colors, label):
    h = height(rows)
    out = Image.new("RGBA", (W, h), (198, 198, 198, 255))
    for name in LAYERS:
        layer = layers[name]
        tint = {"body": colors[0], "flap": colors[1], "web": colors[2]}.get(name)
        if tint is not None:
            px = layer.load()
            tinted = Image.new("RGBA", layer.size)
            tp = tinted.load()
            for x in range(W):
                for y in range(h):
                    r, g, b, a = px[x, y]
                    tp[x, y] = (r * tint[0] // 255, g * tint[1] // 255, b * tint[2] // 255, a if a >= 26 else 0)
            out.alpha_composite(tinted)
        else:
            clean = layer.copy()
            p = clean.load()
            for x in range(W):
                for y in range(h):
                    if p[x, y][3] < 26:
                        p[x, y] = (0, 0, 0, 0)
            out.alpha_composite(clean)
    # Title and inventory label stand-ins.
    for x in range(8, 8 + 9 * len(label)):
        for y in range(7, 13):
            if (x - 8) % 9 < 7:
                out.putpixel((x, y), (40, 26, 16, 255))
    for x in range(8, 35):
        for y in range(18 * rows + 21, 18 * rows + 27):
            if (x - 8) % 9 < 7:
                out.putpixel((x, y), (64, 64, 64, 255))
    return out


def main():
    root = Path(sys.argv[1]) / PACK
    preview_dir = Path(sys.argv[2]) if len(sys.argv) > 2 else None
    tex = root / "resourcepack/assets/minecraft/textures" / TEXTURE_DIR
    tex.mkdir(parents=True, exist_ok=True)
    yml = ["# 由 plugin-workspace/SiciliaBackpacks/tools/backpack_gui.py 生成，勿手改。背包窗口标题下的整窗底图，",
           "# 每档 5 层（base/body/flap/web/detail），body/flap/web 是灰度图，由 SiciliaBackpacks 按背包染色着色。",
           "images:"]
    sheets = []
    for tier in range(1, 7):
        rows = 4 if tier == 1 else 6
        layers = draw(rows, tier)
        for name, img in layers.items():
            img.save(tex / f"r{tier}_{name}.png")
            yml += [f"  {PACK}:backpack_gui_r{tier}_{name}:",
                    f"    height: {height(rows)}",
                    f"    ascent: {ASCENT}",
                    f"    font: {FONT}",
                    f"    file: minecraft:{TEXTURE_DIR}/r{tier}_{name}.png"]
        if preview_dir:
            sheets.append(preview(layers, rows, [(0x9C, 0x61, 0x34), (0xBB, 0x83, 0x50), (0x6F, 0x4B, 0x2D)], "背包名字"))
            sheets.append(preview(layers, rows, [(0x3B, 0x5D, 0x8C), (0x2E, 0x46, 0x6B), (0xC9, 0xA2, 0x3A)], "背包名字"))
    (root / "configuration/backpack_gui.yml").write_text("\n".join(yml) + "\n", encoding="utf-8")
    if preview_dir:
        preview_dir.mkdir(parents=True, exist_ok=True)
        sheet = Image.new("RGBA", (2 * (W + 8), sum(img.height + 8 for img in sheets[::2])), (60, 60, 60, 255))
        y = 0
        for i in range(0, len(sheets), 2):
            sheet.alpha_composite(sheets[i], (0, y))
            sheet.alpha_composite(sheets[i + 1], (W + 8, y))
            y += sheets[i].height + 8
        sheet = sheet.resize((sheet.width * 2, sheet.height * 2), Image.NEAREST)
        sheet.save(preview_dir / "backpack_gui_preview.png")
        print(preview_dir / "backpack_gui_preview.png")
    print(tex)


if __name__ == "__main__":
    main()

"""Draws the <b>公会之家归乡石 / Guildhouse Home Stone</b> item texture (32x32 RGBA).

<h2>Design</h2>
An ornate Landsol hearthstone medallion matching the mod's palette (see ``gen_token_texture.py``):

* a deep slate-blue rounded oval outline so the stone pops against both light and dark inventory slots;
* a golden filigree frame with four cardinal crown notches;
* a luminous cyan-emerald magic crystal core;
* a tiny warm golden cottage / hearth crest in the centre so the item reads immediately as "return home";
* a bright upper-left specular glint for crystal depth at 16x16.

Run:

    python tools/gen_home_stone_texture.py [--check]
"""

from __future__ import annotations

import argparse
import os
import sys

from PIL import Image, ImageDraw

SIZE = 32

OUTPUT = os.path.join(
    "src", "main", "resources", "assets", "astrum", "textures", "item", "home_stone.png"
)

BODY = (18, 26, 44, 255)
GOLD_DARK = (196, 138, 28, 255)
GOLD = (255, 204, 68, 255)
GOLD_LIGHT = (255, 238, 152, 255)
CORE_DARK = (26, 126, 138, 255)
CORE_MID = (66, 198, 194, 255)
CORE_LIGHT = (154, 244, 232, 255)
WARM_GLOW = (255, 224, 120, 255)
GLINT = (244, 255, 255, 255)


def draw() -> Image.Image:
    """Returns the 32x32 RGBA Home Stone medallion."""
    img = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    pen = ImageDraw.Draw(img)

    # Outer dark outline (rounded heirloom hearthstone silhouette)
    pen.ellipse([4, 3, 27, 28], fill=BODY)

    # Golden outer bezel with shading
    pen.ellipse([5, 4, 26, 27], fill=GOLD_DARK)
    pen.ellipse([6, 5, 25, 26], fill=GOLD)

    # Top hanging loop / crest finial
    pen.rectangle([13, 1, 18, 5], fill=BODY)
    pen.rectangle([14, 2, 17, 5], fill=GOLD)
    pen.point((15, 2), fill=GOLD_LIGHT)
    pen.point((16, 2), fill=GOLD_LIGHT)

    # Four cardinal gold accents (north/south/east/west)
    for x, y in ((15, 4), (16, 4), (15, 27), (16, 27), (5, 15), (5, 16), (26, 15), (26, 16)):
        pen.point((x, y), fill=GOLD_LIGHT)

    # Inner dark recess + faceted cyan-emerald crystal core
    pen.ellipse([7, 6, 24, 25], fill=BODY)
    pen.ellipse([8, 7, 23, 24], fill=CORE_DARK)
    pen.ellipse([9, 8, 22, 22], fill=CORE_MID)
    # Upper-left lit crescent
    pen.pieslice([9, 8, 22, 22], start=150, end=310, fill=CORE_LIGHT)

    # Warm golden cottage / hearth crest inside the stone (reads as "home" even at 16px)
    # Pitched roof
    pen.polygon([(15, 11), (16, 11), (21, 16), (10, 16)], fill=BODY)
    pen.polygon([(15, 12), (16, 12), (20, 16), (11, 16)], fill=GOLD_LIGHT)
    # Cottage walls
    pen.rectangle([12, 16, 19, 21], fill=BODY)
    pen.rectangle([13, 16, 18, 20], fill=GOLD)
    # Glowing doorway in center
    pen.rectangle([15, 18, 16, 20], fill=WARM_GLOW)

    # Crisp specular crystal glints
    pen.rectangle([10, 9, 11, 10], fill=GLINT)
    pen.point((12, 9), fill=GLINT)

    return img


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--check",
        action="store_true",
        help="verify the committed texture instead of writing it",
    )
    args = parser.parse_args(argv)

    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    path = os.path.join(root, OUTPUT)
    wanted = draw()

    if args.check:
        if not os.path.isfile(path):
            raise SystemExit("missing committed texture: " + path)
        with Image.open(path) as image:
            committed = image.convert("RGBA")
        if committed.size != (SIZE, SIZE):
            raise SystemExit(f"{path} is {committed.size}, expected {SIZE}x{SIZE}")
        if committed.tobytes() != wanted.tobytes():
            raise SystemExit(
                f"{path} does not match gen_home_stone_texture.py (run without --check)"
            )
        print(f"ok: {OUTPUT} is {SIZE}x{SIZE} RGBA and matches the drawn shape")
        return 0

    os.makedirs(os.path.dirname(path), exist_ok=True)
    wanted.save(path, format="PNG", optimize=True)
    print(f"wrote {path} ({SIZE}x{SIZE})")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

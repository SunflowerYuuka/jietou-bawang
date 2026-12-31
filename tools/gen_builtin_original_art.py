"""Generates 100% original, self-drawn built-in textures for the Astrum core mod.

Why this exists
---------------
Official Cygames-derived textures are excluded from the repository and mod JAR via ``.gitignore``
and distributed separately in ``astrum-assets.zip``. Without that optional resource pack, the core
mod previously fell back to a grey "please install resource pack" placeholder or magenta
checkerboards, and 119 ``mob_effect`` icons shared a single placeholder copy.

This generator produces a complete, cohesive, 100% original Landsol-inspired art set:

1. ``src/main/builtin_resources/assets/astrum/textures/`` (bundled into ``astrum-*.jar`` by
   ``build.gradle``, committed to git, overridden automatically when ``astrum-assets.zip`` is enabled):
   - 88 character portraits (22 characters x base / 1* / 3* / 6*, 64x64)
   - 44 character stills (22 characters x 3* / 6*, 512x288)
   - 88 character skill icons (64x64)
   - 22 character cards + 1 blank character card (64x64) + 1 memory token (32x32)
   - 2 character marker mob effects: ``counter.png`` & ``spirit.png`` (16x16)
   - 3 UI textures: ``gui/book_panel.png`` (48x48), ``gui/ub_gauge_track.png`` & ``fill`` (256x24)
   - 2 UB particle strips: ``particle/ub_mote.png`` (384x64) & ``particle/ub_spark.png`` (640x64)

2. ``src/main/resources/assets/astrum/textures/`` (always shipped in JAR, upgraded from shared
   placeholders to distinct original icons):
   - 28 generic combat ``mob_effect/*.png`` icons (16x16 hand-crafted pixel art)
   - 91 per-skill ``mob_effect/skill/astrum/<char>/<skill>.png`` icons (16x16)
   - ``gui/skillicon/sheffy_sp1.png`` (64x64 Ice Dragon Mark)

Zero official/unpacked files are read by this script. Everything is procedurally painted with PIL.
"""

from __future__ import annotations

import json
import math
import os
import random
from dataclasses import dataclass
from typing import Dict, List, Tuple

from PIL import Image, ImageChops, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BUILTIN_TEX = os.path.join(ROOT, "src", "main", "builtin_resources", "assets", "astrum", "textures")
MAIN_TEX = os.path.join(ROOT, "src", "main", "resources", "assets", "astrum", "textures")
CHAR_DIR = os.path.join(ROOT, "src", "main", "resources", "data", "astrum", "astrum", "character")
SKILL_MANIFEST = os.path.join(ROOT, "src", "main", "resources", "assets", "astrum", "skill_effect_types.json")

Color = Tuple[int, int, int]
RGBA = Tuple[int, int, int, int]


def hx(s: str) -> Color:
    s = s.lstrip("#")
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16))


def rgba(c: Color, a: int = 255) -> RGBA:
    return (c[0], c[1], c[2], max(0, min(255, a)))


def lerp_c(a: Color, b: Color, t: float) -> Color:
    t = max(0.0, min(1.0, t))
    return (
        int(a[0] + (b[0] - a[0]) * t),
        int(a[1] + (b[1] - a[1]) * t),
        int(a[2] + (b[2] - a[2]) * t),
    )


def shade(c: Color, factor: float) -> Color:
    return (
        max(0, min(255, int(c[0] * factor))),
        max(0, min(255, int(c[1] * factor))),
        max(0, min(255, int(c[2] * factor))),
    )


def tint(c: Color, amt: float) -> Color:
    return lerp_c(c, (255, 255, 255), amt)


def save_png(img: Image.Image, path: str) -> None:
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path, "PNG", optimize=True)


@dataclass(frozen=True)
class CharProfile:
    cid: str
    hair: Color
    hair_dark: Color
    eye: Color
    outfit: Color
    outfit_trim: Color
    primary: Color
    secondary: Color
    hair_style: str   # long, twin, ponytail, bob, wave, short, braid
    accessory: str    # crown, elf_ears, cat_ears, rabbit_ears, dragon_horns, cap, ribbon, maid, goggles, bear, bell, flower, idol, halo, flame_ribbon, visor, thread_bow, hairband
    motif: str        # sword, spear, staff, bow, fist, hammer, bell, music, bomb, thread, ice, petal, shield, flame, wind
    mood: str = "smile"  # smile, cheer, cool, gentle, fierce


PROFILES: Dict[str, CharProfile] = {
    "pecorine": CharProfile(
        "pecorine", hx("#F5A642"), hx("#B8621B"), hx("#3A86FF"),
        hx("#FFF8E8"), hx("#3B78E7"), hx("#FFD452"), hx("#FFF6D6"),
        "wave", "crown", "sword", "cheer",
    ),
    "kokkoro": CharProfile(
        "kokkoro", hx("#ECEFF4"), hx("#B0BAC9"), hx("#2FB886"),
        hx("#F5FAF7"), hx("#3AB78F"), hx("#5EEAD4"), hx("#FDE68A"),
        "short", "elf_ears", "spear", "gentle",
    ),
    "kyaru": CharProfile(
        "kyaru", hx("#2A2438"), hx("#161122"), hx("#32C88A"),
        hx("#3C2754"), hx("#A855F7"), hx("#B266FF"), hx("#64E6FF"),
        "twin", "cat_ears", "staff", "cool",
    ),
    "djeeta": CharProfile(
        "djeeta", hx("#8B5A3C"), hx("#54311E"), hx("#D99B26"),
        hx("#2D62B8"), hx("#F5D77F"), hx("#48D1FF"), hx("#FFE678"),
        "ponytail", "ribbon", "sword", "cheer",
    ),
    "hiyori": CharProfile(
        "hiyori", hx("#F48A62"), hx("#B54B2E"), hx("#F59E0B"),
        hx("#FF6B8B"), hx("#FFE57F"), hx("#FF85A2"), hx("#FFE169"),
        "bob", "cat_ears", "fist", "cheer",
    ),
    "yui": CharProfile(
        "yui", hx("#F79BB4"), hx("#C45B7B"), hx("#E85D75"),
        hx("#FFF0F5"), hx("#F472B6"), hx("#FDA4AF"), hx("#FEF08A"),
        "bob", "flower", "petal", "gentle",
    ),
    "rei": CharProfile(
        "rei", hx("#4B5B9A"), hx("#2B3563"), hx("#41B8B8"),
        hx("#274C77"), hx("#6EE7D8"), hx("#5CE8D8"), hx("#E6FFF9"),
        "long", "hairband", "wind", "cool",
    ),
    "kyoka": CharProfile(
        "kyoka", hx("#559CE8"), hx("#2B5FA3"), hx("#3B82F6"),
        hx("#EAF4FF"), hx("#60A5FA"), hx("#4DA6FF"), hx("#E8F7FF"),
        "twin", "elf_ears", "ice", "cool",
    ),
    "christina": CharProfile(
        "christina", hx("#B8323A"), hx("#6B161E"), hx("#F5B82E"),
        hx("#2C1A24"), hx("#EAB308"), hx("#FF5C77"), hx("#FFE382"),
        "wave", "crown", "sword", "fierce",
    ),
    "muimi": CharProfile(
        "muimi", hx("#D94552"), hx("#851E2A"), hx("#EF4444"),
        hx("#2B2638"), hx("#F43F5E"), hx("#FF4757"), hx("#FFD166"),
        "long", "visor", "sword", "fierce",
    ),
    "saren": CharProfile(
        "saren", hx("#F2C96B"), hx("#B5842A"), hx("#5BA4E6"),
        hx("#FFF4E6"), hx("#E65C3A"), hx("#FF5E2B"), hx("#FFD15C"),
        "ponytail", "flame_ribbon", "flame", "smile",
    ),
    "shizuru": CharProfile(
        "shizuru", hx("#5A3E4B"), hx("#36202C"), hx("#A855F7"),
        hx("#FAF5FF"), hx("#FACC15"), hx("#FFE47A"), hx("#FFFFFF"),
        "ponytail", "halo", "shield", "gentle",
    ),
    "rino": CharProfile(
        "rino", hx("#D95E52"), hx("#91322A"), hx("#E67E45"),
        hx("#FFF1E6"), hx("#F59E0B"), hx("#FFD866"), hx("#FFF8E0"),
        "ponytail", "ribbon", "bow", "cheer",
    ),
    "nozomi": CharProfile(
        "nozomi", hx("#F48FB1"), hx("#B84A73"), hx("#EC4899"),
        hx("#FFF0F6"), hx("#F472B6"), hx("#F472B6"), hx("#FDE047"),
        "wave", "idol", "music", "cheer",
    ),
    "ayane": CharProfile(
        "ayane", hx("#B87B56"), hx("#7A492D"), hx("#D97706"),
        hx("#FFF5EB"), hx("#F59E0B"), hx("#FFB347"), hx("#FFF3D1"),
        "bob", "bear", "hammer", "cheer",
    ),
    "kurumi": CharProfile(
        "kurumi", hx("#37364A"), hx("#1D1C2B"), hx("#60A5FA"),
        hx("#EEF6FF"), hx("#93C5FD"), hx("#A8D8FF"), hx("#FFE985"),
        "twin", "bell", "bell", "gentle",
    ),
    "chika": CharProfile(
        "chika", hx("#9C6B4E"), hx("#633E29"), hx("#34D399"),
        hx("#ECFDF5"), hx("#38BDF8"), hx("#7DD3FC"), hx("#A7F3D0"),
        "long", "flower", "music", "gentle",
    ),
    "mimi": CharProfile(
        "mimi", hx("#F8A5B8"), hx("#C7637E"), hx("#FB7185"),
        hx("#FFF5F7"), hx("#FDE047"), hx("#FF9EB5"), hx("#FFF4B8"),
        "short", "rabbit_ears", "spear", "cheer",
    ),
    "misogi": CharProfile(
        "misogi", hx("#E87A3E"), hx("#A34618"), hx("#F59E0B"),
        hx("#2E4A62"), hx("#FF7849"), hx("#FF7849"), hx("#FFE45E"),
        "short", "goggles", "bomb", "cheer",
    ),
    "suzume": CharProfile(
        "suzume", hx("#8C6750"), hx("#593D2D"), hx("#34D399"),
        hx("#2A2F3D"), hx("#FFFFFF"), hx("#6EE7B7"), hx("#ECFFF8"),
        "bob", "maid", "wind", "smile",
    ),
    "tsumugi": CharProfile(
        "tsumugi", hx("#8C6B5A"), hx("#573E32"), hx("#C084FC"),
        hx("#FAF5FF"), hx("#E879F9"), hx("#E879F9"), hx("#FDA4AF"),
        "braid", "thread_bow", "thread", "smile",
    ),
    "sheffy": CharProfile(
        "sheffy", hx("#9BD4F5"), hx("#5295C9"), hx("#38BDF8"),
        hx("#EFF9FF"), hx("#60A5FA"), hx("#6BE2FF"), hx("#EAF9FF"),
        "long", "dragon_horns", "ice", "cool",
    ),
}

# Semantic glyph mapping for each character's skill icon filename
SKILL_GLYPHS: Dict[str, Tuple[str, str]] = {
    # (glyph_kind, tier_kind: ub | main | ex | sp)
    "ayane_ub": ("hammer_burst", "ub"),
    "ayane_main1": ("hammer_smash", "main"),
    "ayane_main2": ("wind_cyclone", "main"),
    "ayane_ex": ("ex_power", "ex"),
    "chika_ub": ("music_heal", "ub"),
    "chika_main1": ("music_buff", "main"),
    "chika_main2": ("spirit_lullaby", "main"),
    "chika_ex": ("ex_magic", "ex"),
    "christina_ub": ("royal_slash", "ub"),
    "christina_main1": ("aura_buff", "main"),
    "christina_main2": ("pierce_thrust", "main"),
    "christina_ex": ("ex_power", "ex"),
    "djeeta_ub": ("tempest_blades", "ub"),
    "djeeta_main1": ("wide_slash", "main"),
    "djeeta_main2": ("charge_burst", "main"),
    "djeeta_ex": ("ex_power", "ex"),
    "hiyori_ub": ("cat_rush", "ub"),
    "hiyori_main1": ("cat_paw", "main"),
    "hiyori_main2": ("combo_strike", "main"),
    "hiyori_ex": ("ex_power", "ex"),
    "kokkoro_ub": ("aurora_heal", "ub"),
    "kokkoro_main1": ("triple_spear", "main"),
    "kokkoro_main2": ("speed_wing", "main"),
    "kokkoro_ex": ("ex_leaf", "ex"),
    "kurumi_ub": ("bell_shock", "ub"),
    "kurumi_main1": ("bell_shield", "main"),
    "kurumi_main2": ("bell_ring", "main"),
    "kurumi_ex": ("ex_shield", "ex"),
    "kyaru_ub": ("dark_burst", "ub"),
    "kyaru_main1": ("lightning_orb", "main"),
    "kyaru_main2": ("armor_break", "main"),
    "kyaru_ex": ("ex_magic", "ex"),
    "kyoka_ub": ("cosmic_beam", "ub"),
    "kyoka_main1": ("ice_lance", "main"),
    "kyoka_main2": ("mana_boost", "main"),
    "kyoka_ex": ("ex_magic", "ex"),
    "mimi_ub": ("bunny_slash", "ub"),
    "mimi_main1": ("hop_strike", "main"),
    "mimi_main2": ("cheer_star", "main"),
    "mimi_ex": ("ex_power", "ex"),
    "misogi_ub": ("bomb_blast", "ub"),
    "misogi_main1": ("ink_splash", "main"),
    "misogi_main2": ("water_orb", "main"),
    "misogi_ex": ("ex_shield", "ex"),
    "muimi_ub": ("tenrou_sword", "ub"),
    "muimi_main1": ("shock_strike", "main"),
    "muimi_main2": ("taunt_break", "main"),
    "muimi_ex": ("ex_power", "ex"),
    "nozomi_ub": ("stage_encore", "ub"),
    "nozomi_main1": ("sound_slash", "main"),
    "nozomi_main2": ("music_heal", "main"),
    "nozomi_ex": ("ex_shield", "ex"),
    "pecorine_ub": ("princess_strike", "ub"),
    "pecorine_main1": ("lunch_heal", "main"),
    "pecorine_main2": ("heavy_slash", "main"),
    "pecorine_ex": ("ex_shield", "ex"),
    "rei_ub": ("wind_storm", "ub"),
    "rei_main1": ("wind_thrust", "main"),
    "rei_main2": ("counter_blade", "main"),
    "rei_ex": ("ex_power", "ex"),
    "rino_ub": ("arrow_rain", "ub"),
    "rino_main1": ("focus_eye", "main"),
    "rino_main2": ("pierce_arrow", "main"),
    "rino_ex": ("ex_power", "ex"),
    "saren_ub": ("phoenix_flame", "ub"),
    "saren_main1": ("flame_slash", "main"),
    "saren_main2": ("charge_burst", "main"),
    "saren_ex": ("ex_power", "ex"),
    "sheffy_ub": ("ice_dragon_ub", "ub"),
    "sheffy_main1": ("ice_boots", "main"),
    "sheffy_main2": ("frozen_lake", "main"),
    "sheffy_sp1": ("ice_dragon_mark", "sp"),
    "sheffy_ex": ("ex_ice", "ex"),
    "shizuru_ub": ("holy_smite", "ub"),
    "shizuru_main1": ("holy_heal", "main"),
    "shizuru_main2": ("holy_shield", "main"),
    "shizuru_ex": ("ex_shield", "ex"),
    "suzume_ub": ("wind_cyclone", "ub"),
    "suzume_main1": ("wind_burst", "main"),
    "suzume_main2": ("maid_heal", "main"),
    "suzume_ex": ("ex_magic", "ex"),
    "tsumugi_ub": ("thread_cage", "ub"),
    "tsumugi_main1": ("thread_bind", "main"),
    "tsumugi_main2": ("spiral_net", "main"),
    "tsumugi_ex": ("ex_shield", "ex"),
    "yui_ub": ("petal_heal", "ub"),
    "yui_main1": ("petal_shot", "main"),
    "yui_main2": ("petal_shield", "main"),
    "yui_ex": ("ex_magic", "ex"),
}


# ---------------------------------------------------------------------------
# Common vector drawing helpers
# ---------------------------------------------------------------------------

def draw_gradient_bg(w: int, h: int, top_c: Color, bot_c: Color, diag: float = 0.25) -> Image.Image:
    img = Image.new("RGBA", (w, h))
    px = img.load()
    for y in range(h):
        ty = y / max(1, h - 1)
        for x in range(w):
            tx = x / max(1, w - 1)
            t = max(0.0, min(1.0, ty * (1.0 - diag) + tx * diag))
            c = lerp_c(top_c, bot_c, t)
            px[x, y] = (c[0], c[1], c[2], 255)
    return img


def draw_star4(draw: ImageDraw.ImageDraw, cx: float, cy: float, r_out: float, r_in: float, fill: RGBA, outline: RGBA | None = None) -> None:
    pts = []
    for i in range(8):
        ang = i * math.pi / 4.0 - math.pi / 2.0
        r = r_out if i % 2 == 0 else r_in
        pts.append((cx + math.cos(ang) * r, cy + math.sin(ang) * r))
    draw.polygon(pts, fill=fill, outline=outline)


def draw_star5(draw: ImageDraw.ImageDraw, cx: float, cy: float, r_out: float, r_in: float, fill: RGBA, outline: RGBA | None = None) -> None:
    pts = []
    for i in range(10):
        ang = i * math.pi / 5.0 - math.pi / 2.0
        r = r_out if i % 2 == 0 else r_in
        pts.append((cx + math.cos(ang) * r, cy + math.sin(ang) * r))
    draw.polygon(pts, fill=fill, outline=outline)


def draw_magic_circle(layer: Image.Image, cx: float, cy: float, radius: float, color: Color, alpha: int = 120, width: int = 2) -> None:
    d = ImageDraw.Draw(layer)
    col = rgba(color, alpha)
    d.ellipse([cx - radius, cy - radius, cx + radius, cy + radius], outline=col, width=width)
    r2 = radius * 0.84
    d.ellipse([cx - r2, cy - r2, cx + r2, cy + r2], outline=rgba(color, int(alpha * 0.75)), width=max(1, width - 1))
    # Hexagram inside
    for offset in (0.0, math.pi / 3.0):
        pts = [
            (cx + math.cos(offset + k * 2 * math.pi / 3) * r2,
             cy + math.sin(offset + k * 2 * math.pi / 3) * r2)
            for k in range(3)
        ]
        d.polygon(pts, outline=rgba(color, int(alpha * 0.65)), width=max(1, width - 1))
    # Small orbital dots
    for k in range(12):
        ang = k * math.pi / 6.0
        px = cx + math.cos(ang) * radius * 0.92
        py = cy + math.sin(ang) * radius * 0.92
        d.ellipse([px - 2, py - 2, px + 2, py + 2], fill=col)


def draw_glow_disc(base: Image.Image, cx: float, cy: float, radius: float, color: Color, peak_alpha: int = 140) -> None:
    overlay = Image.new("RGBA", base.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(overlay)
    steps = 12
    for i in range(steps, 0, -1):
        frac = i / steps
        r = radius * frac
        a = int(peak_alpha * ((1.0 - frac) ** 1.6) * 0.45)
        if a > 0:
            d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=rgba(color, a))
    base.alpha_composite(overlay)


# ---------------------------------------------------------------------------
# 1. Original Anime Chibi Character Renderer (used by Portraits & Stills)
# ---------------------------------------------------------------------------

def draw_chibi_character(
    canvas: Image.Image,
    p: CharProfile,
    cx: float,
    cy: float,
    scale: float,
    tier: int = 3,
    show_bust: bool = True,
) -> None:
    """Draws an original, clean anime-chibi portrait/bust centered around (cx, cy)."""
    d = ImageDraw.Draw(canvas)
    s = scale
    skin = hx("#FFE7D9")
    skin_shadow = hx("#F2C2AC")
    outline = shade(p.hair_dark, 0.55)
    ol_w = max(2, int(round(3.2 * s)))

    # --- Back aura / halo for special accessories or 6* ---
    if tier == 6:
        draw_glow_disc(canvas, cx, cy - 10 * s, 118 * s, tint(p.primary, 0.35), 185)
        # Golden rays
        ray_layer = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
        rd = ImageDraw.Draw(ray_layer)
        for k in range(12):
            ang = k * math.pi / 6.0 + 0.12
            r_in = 42 * s
            r_out = 128 * s
            w_ang = 0.085
            pts = [
                (cx + math.cos(ang - w_ang) * r_in, cy + math.sin(ang - w_ang) * r_in),
                (cx + math.cos(ang - w_ang * 1.4) * r_out, cy + math.sin(ang - w_ang * 1.4) * r_out),
                (cx + math.cos(ang + w_ang * 1.4) * r_out, cy + math.sin(ang + w_ang * 1.4) * r_out),
                (cx + math.cos(ang + w_ang) * r_in, cy + math.sin(ang + w_ang) * r_in),
            ]
            rd.polygon(pts, fill=rgba(hx("#FFF2B2"), 62))
        canvas.alpha_composite(ray_layer)
        d = ImageDraw.Draw(canvas)

    # --- Back Hair ---
    hx0 = cx
    hy0 = cy - 6 * s
    if p.hair_style in ("long", "wave"):
        # Flowing long hair behind shoulders
        pts = [
            (hx0 - 66 * s, hy0 - 20 * s),
            (hx0 - 80 * s, hy0 + 48 * s),
            (hx0 - 68 * s, hy0 + 112 * s),
            (hx0 + 68 * s, hy0 + 112 * s),
            (hx0 + 80 * s, hy0 + 48 * s),
            (hx0 + 66 * s, hy0 - 20 * s),
        ]
        d.polygon(pts, fill=rgba(p.hair_dark), outline=rgba(outline), width=ol_w)
        # Inner lighter sheen
        d.polygon(
            [(hx0 - 54 * s, hy0), (hx0 - 62 * s, hy0 + 104 * s), (hx0 + 62 * s, hy0 + 104 * s), (hx0 + 54 * s, hy0)],
            fill=rgba(p.hair),
        )
    elif p.hair_style == "twin":
        # Twin-tails left and right
        for side in (-1, 1):
            tx = hx0 + side * 66 * s
            d.ellipse(
                [tx - 24 * s, hy0 - 16 * s, tx + 24 * s, hy0 + 78 * s],
                fill=rgba(p.hair), outline=rgba(outline), width=ol_w,
            )
            # Tail tip
            d.polygon(
                [(tx - 16 * s, hy0 + 44 * s), (tx + side * 12 * s, hy0 + 102 * s), (tx + 16 * s, hy0 + 44 * s)],
                fill=rgba(p.hair_dark), outline=rgba(outline), width=max(1, ol_w - 1),
            )
            # Hair tie
            d.ellipse(
                [hx0 + side * 50 * s - 10 * s, hy0 - 20 * s, hx0 + side * 50 * s + 10 * s, hy0],
                fill=rgba(p.outfit_trim), outline=rgba(outline), width=max(1, ol_w - 1),
            )
    elif p.hair_style == "ponytail":
        # Side-swept high ponytail
        d.ellipse(
            [hx0 + 26 * s, hy0 - 68 * s, hx0 + 96 * s, hy0 + 40 * s],
            fill=rgba(p.hair), outline=rgba(outline), width=ol_w,
        )
        d.polygon(
            [(hx0 + 58 * s, hy0 + 10 * s), (hx0 + 98 * s, hy0 + 82 * s), (hx0 + 42 * s, hy0 + 54 * s)],
            fill=rgba(p.hair_dark), outline=rgba(outline), width=max(1, ol_w - 1),
        )
    elif p.hair_style == "braid":
        # Twin braids draped forward-side
        for side in (-1, 1):
            for k in range(4):
                bx = hx0 + side * (56 - k * 2) * s
                by = hy0 + (18 + k * 20) * s
                d.ellipse(
                    [bx - 13 * s, by - 12 * s, bx + 13 * s, by + 12 * s],
                    fill=rgba(p.hair if k % 2 == 0 else p.hair_dark),
                    outline=rgba(outline), width=max(1, ol_w - 1),
                )
    elif p.hair_style == "bob":
        d.ellipse(
            [hx0 - 70 * s, hy0 - 52 * s, hx0 + 70 * s, hy0 + 56 * s],
            fill=rgba(p.hair_dark), outline=rgba(outline), width=ol_w,
        )
    else:  # short
        d.ellipse(
            [hx0 - 66 * s, hy0 - 56 * s, hx0 + 66 * s, hy0 + 36 * s],
            fill=rgba(p.hair_dark), outline=rgba(outline), width=ol_w,
        )

    # --- Shoulders / Outfit Bust ---
    if show_bust:
        by = cy + 50 * s
        # Shoulders base
        d.rounded_rectangle(
            [cx - 58 * s, by, cx + 58 * s, by + 84 * s],
            radius=int(30 * s),
            fill=rgba(p.outfit), outline=rgba(outline), width=ol_w,
        )
        # Cape / collar accent
        d.polygon(
            [
                (cx - 46 * s, by + 4 * s),
                (cx, by + 36 * s),
                (cx + 46 * s, by + 4 * s),
                (cx + 38 * s, by - 2 * s),
                (cx, by + 20 * s),
                (cx - 38 * s, by - 2 * s),
            ],
            fill=rgba(p.outfit_trim), outline=rgba(outline), width=max(1, ol_w - 1),
        )
        # Center ribbon / brooch
        d.polygon(
            [(cx - 18 * s, by + 20 * s), (cx, by + 28 * s), (cx - 14 * s, by + 40 * s)],
            fill=rgba(p.primary), outline=rgba(outline), width=max(1, ol_w - 1),
        )
        d.polygon(
            [(cx + 18 * s, by + 20 * s), (cx, by + 28 * s), (cx + 14 * s, by + 40 * s)],
            fill=rgba(p.primary), outline=rgba(outline), width=max(1, ol_w - 1),
        )
        d.ellipse(
            [cx - 7 * s, by + 20 * s, cx + 7 * s, by + 34 * s],
            fill=rgba(tint(p.secondary, 0.3)), outline=rgba(outline), width=max(1, ol_w - 1),
        )
        # Neck
        d.rounded_rectangle(
            [cx - 13 * s, cy + 36 * s, cx + 13 * s, by + 16 * s],
            radius=int(6 * s),
            fill=rgba(skin_shadow),
        )

    # --- Elf Ears (behind side locks) ---
    if p.accessory == "elf_ears":
        for side in (-1, 1):
            pts = [
                (cx + side * 46 * s, cy + 6 * s),
                (cx + side * 76 * s, cy - 4 * s),
                (cx + side * 52 * s, cy + 24 * s),
            ]
            d.polygon(pts, fill=rgba(skin), outline=rgba(outline), width=max(1, ol_w - 1))

    # --- Main Hair Crown Volume ---
    d.ellipse(
        [cx - 64 * s, cy - 72 * s, cx + 64 * s, cy + 44 * s],
        fill=rgba(p.hair), outline=rgba(outline), width=ol_w,
    )

    # --- Face ---
    d.ellipse(
        [cx - 50 * s, cy - 42 * s, cx + 50 * s, cy + 50 * s],
        fill=rgba(skin), outline=rgba(outline), width=ol_w,
    )
    # Soft blush
    blush_layer = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    bd = ImageDraw.Draw(blush_layer)
    for side in (-1, 1):
        bx = cx + side * 29 * s
        by = cy + 21 * s
        bd.ellipse([bx - 11 * s, by - 6 * s, bx + 11 * s, by + 6 * s], fill=(255, 130, 155, 95))
    canvas.alpha_composite(blush_layer)
    d = ImageDraw.Draw(canvas)

    # --- Anime Eyes ---
    eye_y = cy + 6 * s
    for side in (-1, 1):
        ex = cx + side * 21 * s
        # Sclera
        d.ellipse([ex - 13 * s, eye_y - 14 * s, ex + 13 * s, eye_y + 13 * s], fill=(255, 255, 255, 255))
        # Iris base
        d.ellipse([ex - 10.5 * s, eye_y - 11.5 * s, ex + 10.5 * s, eye_y + 11.5 * s], fill=rgba(p.eye))
        # Upper iris darker shadow
        d.pieslice(
            [ex - 10.5 * s, eye_y - 11.5 * s, ex + 10.5 * s, eye_y + 11.5 * s],
            start=190, end=350, fill=rgba(shade(p.eye, 0.62)),
        )
        # Lower iris luminous crescent
        d.pieslice(
            [ex - 8 * s, eye_y - 7 * s, ex + 8 * s, eye_y + 10 * s],
            start=25, end=155, fill=rgba(tint(p.eye, 0.52)),
        )
        # Pupil
        d.ellipse([ex - 4.5 * s, eye_y - 4.5 * s, ex + 4.5 * s, eye_y + 4.5 * s], fill=rgba(shade(p.eye, 0.35)))
        # Upper eyelash arc
        d.arc(
            [ex - 13.5 * s, eye_y - 15 * s, ex + 13.5 * s, eye_y + 12 * s],
            start=195, end=345, fill=rgba(outline), width=max(2, int(4.5 * s)),
        )
        # Specular eye catchlights
        d.ellipse([ex - 6.5 * s, eye_y - 8.5 * s, ex - 0.5 * s, eye_y - 2.5 * s], fill=(255, 255, 255, 255))
        d.ellipse([ex + 2.5 * s, eye_y + 2.5 * s, ex + 6.5 * s, eye_y + 6.5 * s], fill=(255, 255, 255, 230))

    # --- Mouth ---
    my = cy + 28 * s
    if p.mood == "cheer":
        d.pieslice([cx - 9 * s, my - 4 * s, cx + 9 * s, my + 11 * s], start=0, end=180, fill=(235, 110, 125, 255), outline=rgba(outline), width=max(1, int(2 * s)))
    elif p.mood == "cool":
        d.arc([cx - 7 * s, my - 2 * s, cx + 7 * s, my + 5 * s], start=15, end=165, fill=rgba(outline), width=max(2, int(2.4 * s)))
    elif p.mood == "fierce":
        d.arc([cx - 9 * s, my - 4 * s, cx + 9 * s, my + 7 * s], start=10, end=170, fill=rgba(outline), width=max(2, int(2.6 * s)))
    else:
        d.arc([cx - 8 * s, my - 4 * s, cx + 8 * s, my + 8 * s], start=15, end=165, fill=rgba(outline), width=max(2, int(2.5 * s)))

    # --- Front Bangs & Side Framing Locks ---
    # Side locks
    for side in (-1, 1):
        pts = [
            (cx + side * 44 * s, cy - 34 * s),
            (cx + side * 59 * s, cy + 4 * s),
            (cx + side * 50 * s, cy + 54 * s),
            (cx + side * 38 * s, cy + 24 * s),
        ]
        d.polygon(pts, fill=rgba(p.hair), outline=rgba(outline), width=max(1, ol_w - 1))

    # Forehead bangs (layered spikes)
    bang_pts = [
        (cx - 56 * s, cy - 28 * s),
        (cx - 42 * s, cy - 4 * s),
        (cx - 28 * s, cy - 22 * s),
        (cx - 14 * s, cy - 2 * s),
        (cx, cy - 20 * s),
        (cx + 15 * s, cy - 3 * s),
        (cx + 29 * s, cy - 22 * s),
        (cx + 43 * s, cy - 5 * s),
        (cx + 56 * s, cy - 28 * s),
        (cx + 48 * s, cy - 58 * s),
        (cx, cy - 68 * s),
        (cx - 48 * s, cy - 58 * s),
    ]
    d.polygon(bang_pts, fill=rgba(p.hair), outline=rgba(outline), width=max(1, ol_w - 1))

    # Hair Angel-Ring Highlight
    hl = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    hd = ImageDraw.Draw(hl)
    hl_c = rgba(tint(p.hair, 0.55), 145)
    hd.arc([cx - 44 * s, cy - 56 * s, cx + 44 * s, cy - 12 * s], start=200, end=260, fill=hl_c, width=max(2, int(6 * s)))
    hd.arc([cx - 44 * s, cy - 56 * s, cx + 44 * s, cy - 12 * s], start=280, end=340, fill=hl_c, width=max(2, int(6 * s)))
    canvas.alpha_composite(hl)
    d = ImageDraw.Draw(canvas)

    # --- Signature Head Accessories ---
    top_y = cy - 66 * s
    if p.accessory == "crown":
        pts = [
            (cx - 24 * s, top_y + 10 * s),
            (cx - 28 * s, top_y - 16 * s),
            (cx - 10 * s, top_y - 4 * s),
            (cx, top_y - 22 * s),
            (cx + 10 * s, top_y - 4 * s),
            (cx + 28 * s, top_y - 16 * s),
            (cx + 24 * s, top_y + 10 * s),
        ]
        d.polygon(pts, fill=rgba(hx("#FFD452")), outline=rgba(hx("#8A5A10")), width=max(1, ol_w - 1))
        d.ellipse([cx - 4 * s, top_y - 2 * s, cx + 4 * s, top_y + 6 * s], fill=rgba(p.eye))
    elif p.accessory == "cat_ears":
        for side in (-1, 1):
            ex = cx + side * 34 * s
            pts = [(ex - 16 * s, top_y + 14 * s), (ex + side * 8 * s, top_y - 22 * s), (ex + 16 * s, top_y + 16 * s)]
            d.polygon(pts, fill=rgba(p.hair), outline=rgba(outline), width=ol_w)
            inner = [(ex - 7 * s, top_y + 10 * s), (ex + side * 5 * s, top_y - 10 * s), (ex + 7 * s, top_y + 12 * s)]
            d.polygon(inner, fill=rgba(hx("#FFB3C6")))
    elif p.accessory == "rabbit_ears":
        for side in (-1, 1):
            ex = cx + side * 24 * s
            d.ellipse([ex - 11 * s, top_y - 34 * s, ex + 11 * s, top_y + 14 * s], fill=rgba(hx("#FFF5F7")), outline=rgba(outline), width=ol_w)
            d.ellipse([ex - 5 * s, top_y - 24 * s, ex + 5 * s, top_y + 6 * s], fill=rgba(hx("#FF9EB5")))
    elif p.accessory == "dragon_horns":
        for side in (-1, 1):
            ex = cx + side * 36 * s
            pts = [
                (ex - side * 8 * s, top_y + 14 * s),
                (ex + side * 16 * s, top_y - 20 * s),
                (ex + side * 6 * s, top_y + 18 * s),
            ]
            d.polygon(pts, fill=rgba(hx("#B8F2FF")), outline=rgba(hx("#2B6CB0")), width=max(1, ol_w - 1))
        # Ice crystal hairpin
        draw_star4(d, cx - 34 * s, cy - 30 * s, 12 * s, 5 * s, rgba(hx("#7CE8FF")), rgba(hx("#1E6091")))
    elif p.accessory in ("ribbon", "flame_ribbon", "idol", "thread_bow"):
        rc = p.outfit_trim if p.accessory != "flame_ribbon" else hx("#FF5E2B")
        rx = cx + (28 * s if p.accessory != "idol" else -26 * s)
        ry = top_y + 12 * s
        d.polygon([(rx, ry), (rx - 22 * s, ry - 14 * s), (rx - 18 * s, ry + 12 * s)], fill=rgba(rc), outline=rgba(outline), width=max(1, ol_w - 1))
        d.polygon([(rx, ry), (rx + 22 * s, ry - 14 * s), (rx + 18 * s, ry + 12 * s)], fill=rgba(rc), outline=rgba(outline), width=max(1, ol_w - 1))
        d.ellipse([rx - 6 * s, ry - 6 * s, rx + 6 * s, ry + 6 * s], fill=rgba(tint(rc, 0.35)), outline=rgba(outline), width=max(1, ol_w - 1))
        if p.accessory == "idol":
            draw_star5(d, rx, ry, 7 * s, 3 * s, rgba(hx("#FFE066")))
    elif p.accessory == "flower":
        fx, fy = cx - 36 * s, cy - 36 * s
        for k in range(5):
            ang = k * 2 * math.pi / 5.0
            px = fx + math.cos(ang) * 9 * s
            py = fy + math.sin(ang) * 9 * s
            d.ellipse([px - 7 * s, py - 7 * s, px + 7 * s, py + 7 * s], fill=rgba(tint(p.primary, 0.3)), outline=rgba(outline), width=max(1, int(1.5 * s)))
        d.ellipse([fx - 5 * s, fy - 5 * s, fx + 5 * s, fy + 5 * s], fill=rgba(hx("#FFE066")))
    elif p.accessory == "maid":
        # Crisp white maid frill headband
        d.arc([cx - 52 * s, top_y - 4 * s, cx + 52 * s, top_y + 52 * s], start=195, end=345, fill=(255, 255, 255, 255), width=max(3, int(11 * s)))
        d.arc([cx - 52 * s, top_y - 4 * s, cx + 52 * s, top_y + 52 * s], start=195, end=345, fill=rgba(outline), width=max(1, int(2 * s)))
    elif p.accessory == "goggles":
        d.rectangle([cx - 42 * s, top_y + 8 * s, cx + 42 * s, top_y + 22 * s], fill=rgba(hx("#4A3B32")))
        for side in (-1, 1):
            gx = cx + side * 20 * s
            d.ellipse([gx - 14 * s, top_y + 2 * s, gx + 14 * s, top_y + 28 * s], fill=rgba(hx("#60D5FF")), outline=rgba(hx("#D97706")), width=max(2, int(3.5 * s)))
    elif p.accessory == "bear":
        for side in (-1, 1):
            bx = cx + side * 34 * s
            d.ellipse([bx - 13 * s, top_y - 6 * s, bx + 13 * s, top_y + 18 * s], fill=rgba(hx("#D98A4E")), outline=rgba(outline), width=max(1, ol_w - 1))
            d.ellipse([bx - 6 * s, top_y, bx + 6 * s, top_y + 12 * s], fill=rgba(hx("#FFE4C4")))
    elif p.accessory == "bell":
        for side in (-1, 1):
            bx = cx + side * 46 * s
            by = cy - 12 * s
            d.ellipse([bx - 9 * s, by - 9 * s, bx + 9 * s, by + 9 * s], fill=rgba(hx("#FFE066")), outline=rgba(hx("#9A6B12")), width=max(1, ol_w - 1))
    elif p.accessory == "halo":
        d.ellipse([cx - 34 * s, top_y - 16 * s, cx + 34 * s, top_y + 2 * s], outline=rgba(hx("#FFE47A")), width=max(2, int(4 * s)))
    elif p.accessory == "visor":
        d.rounded_rectangle([cx - 44 * s, top_y + 12 * s, cx + 44 * s, top_y + 24 * s], radius=int(5 * s), fill=rgba(hx("#FF4757")), outline=rgba(hx("#FFE066")), width=max(1, int(2 * s)))
    elif p.accessory == "hairband":
        d.arc([cx - 54 * s, top_y + 2 * s, cx + 54 * s, top_y + 62 * s], start=200, end=340, fill=rgba(p.primary), width=max(2, int(6 * s)))


# ---------------------------------------------------------------------------
# 2. Portraits (64x64, 4 tiers: base / _1 / _3 / _6)
# ---------------------------------------------------------------------------

def render_portrait(p: CharProfile, tier: int) -> Image.Image:
    S = 256  # 4x supersample -> 64x64
    if tier == 1:
        top_c = tint(p.primary, 0.55)
        bot_c = tint(p.secondary, 0.35)
    elif tier == 6:
        top_c = lerp_c(p.primary, hx("#FFE066"), 0.28)
        bot_c = shade(p.primary, 0.45)
    else:
        top_c = tint(p.primary, 0.25)
        bot_c = lerp_c(p.primary, p.outfit_trim, 0.45)

    img = draw_gradient_bg(S, S, top_c, bot_c, diag=0.35)
    draw_glow_disc(img, S * 0.5, S * 0.46, S * 0.52, (255, 255, 255), 115)

    # Subtle magic circle behind portrait on 3* / 6*
    if tier >= 3:
        mc = Image.new("RGBA", (S, S), (0, 0, 0, 0))
        draw_magic_circle(mc, S * 0.5, S * 0.5, S * 0.40, (255, 255, 255), alpha=75 if tier == 3 else 135, width=3)
        img.alpha_composite(mc)

    draw_chibi_character(img, p, cx=S * 0.5, cy=S * 0.50, scale=1.02, tier=tier, show_bust=True)

    # Sparkling corner motes
    d = ImageDraw.Draw(img)
    if tier == 6:
        for sx, sy, sr in ((34, 38, 12), (222, 44, 10), (42, 210, 9), (218, 198, 13)):
            draw_star4(d, sx, sy, sr, sr * 0.35, (255, 252, 220, 235))

    # Tier-specific Landsol Frame
    if tier == 1:
        outer_c, inner_c = hx("#B8C4D4"), hx("#F0F5FA")
    elif tier == 3:
        outer_c, inner_c = hx("#D69E2E"), hx("#FFF4C2")
    else:
        outer_c, inner_c = hx("#F59E0B"), hx("#FFF9D6")

    # Outer border + inner bevel
    d.rounded_rectangle([4, 4, S - 5, S - 5], radius=22, outline=rgba(shade(outer_c, 0.55)), width=10)
    d.rounded_rectangle([6, 6, S - 7, S - 7], radius=20, outline=rgba(outer_c), width=6)
    d.rounded_rectangle([12, 12, S - 13, S - 13], radius=16, outline=rgba(inner_c, 220), width=3)

    # Corner studs
    stud_c = hx("#60A5FA") if tier == 3 else (hx("#FF6B9D") if tier == 6 else hx("#E2E8F0"))
    for cx_s, cy_s in ((18, 18), (S - 19, 18), (18, S - 19), (S - 19, S - 19)):
        d.ellipse([cx_s - 7, cy_s - 7, cx_s + 7, cy_s + 7], fill=rgba(outer_c), outline=rgba(shade(outer_c, 0.45)), width=2)
        d.ellipse([cx_s - 4, cy_s - 4, cx_s + 4, cy_s + 4], fill=rgba(stud_c))

    # Star pips along bottom edge
    stars = 1 if tier == 1 else (3 if tier == 3 else 6)
    spacing = 24 if stars <= 3 else 20
    start_x = S * 0.5 - (stars - 1) * spacing * 0.5
    for i in range(stars):
        star_fill = hx("#FF8AC6") if (tier == 6 and i == stars - 1) else hx("#FFE066")
        draw_star5(d, start_x + i * spacing, S - 22, 11, 5, rgba(star_fill), rgba(hx("#7C4A03")))

    return img.resize((64, 64), Image.LANCZOS)


# ---------------------------------------------------------------------------
# 3. Character Cards & Memory Token
# ---------------------------------------------------------------------------

def render_blank_card() -> Image.Image:
    S = 256
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    # Card silhouette with slight vertical aspect
    box = [28, 10, S - 29, S - 11]
    # Drop shadow
    d.rounded_rectangle([box[0] + 4, box[1] + 6, box[2] + 4, box[3] + 6], radius=22, fill=(10, 12, 24, 90))
    # Deep royal blue card body
    body = draw_gradient_bg(S, S, hx("#1E3A8A"), hx("#312E81"), diag=0.4)
    mask = Image.new("L", (S, S), 0)
    ImageDraw.Draw(mask).rounded_rectangle(box, radius=20, fill=255)
    img.paste(body, (0, 0), mask)
    d = ImageDraw.Draw(img)

    # Inner magic circle
    mc = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    draw_magic_circle(mc, S * 0.5, S * 0.5, 68, hx("#FDE68A"), alpha=180, width=3)
    img.alpha_composite(mc)
    d = ImageDraw.Draw(img)

    # Center star crystal
    draw_star4(d, S * 0.5, S * 0.5, 42, 16, rgba(hx("#60D5FF")), rgba(hx("#FFFBEB")))
    draw_star4(d, S * 0.5, S * 0.5, 22, 9, (255, 255, 255, 245))

    # Gold filigree frame
    d.rounded_rectangle(box, radius=20, outline=rgba(hx("#925E12")), width=8)
    d.rounded_rectangle([box[0] + 3, box[1] + 3, box[2] - 3, box[3] - 3], radius=17, outline=rgba(hx("#F5C451")), width=5)
    d.rounded_rectangle([box[0] + 12, box[1] + 12, box[2] - 12, box[3] - 12], radius=12, outline=rgba(hx("#FEF3C7"), 190), width=2)
    for cx_s, cy_s in ((box[0] + 18, box[1] + 18), (box[2] - 18, box[1] + 18), (box[0] + 18, box[3] - 18), (box[2] - 18, box[3] - 18)):
        draw_star4(d, cx_s, cy_s, 10, 4, rgba(hx("#FDE68A")))
    return img.resize((64, 64), Image.LANCZOS)


def render_character_card(p: CharProfile, portrait_64: Image.Image) -> Image.Image:
    S = 256
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    box = [22, 10, S - 23, S - 11]
    # Card base colored by character theme
    body = draw_gradient_bg(S, S, tint(p.primary, 0.2), shade(p.primary, 0.55), diag=0.35)
    mask = Image.new("L", (S, S), 0)
    ImageDraw.Draw(mask).rounded_rectangle(box, radius=20, fill=255)
    img.paste(body, (0, 0), mask)

    # Portrait inset
    inset = portrait_64.resize((176, 176), Image.LANCZOS)
    inset_mask = Image.new("L", (176, 176), 0)
    ImageDraw.Draw(inset_mask).rounded_rectangle([0, 0, 175, 175], radius=14, fill=255)
    img.paste(inset, (40, 26), inset_mask)

    d = ImageDraw.Draw(img)
    # Bottom ribbon plate
    d.rounded_rectangle([40, 206, S - 41, 230], radius=8, fill=rgba(shade(p.outfit_trim, 0.75)), outline=rgba(hx("#FDE68A")), width=3)
    for k in range(3):
        draw_star5(d, S * 0.5 + (k - 1) * 28, 218, 9, 4, rgba(hx("#FFE066")))

    # Gold outer border
    d.rounded_rectangle(box, radius=20, outline=rgba(hx("#8C5811")), width=8)
    d.rounded_rectangle([box[0] + 3, box[1] + 3, box[2] - 3, box[3] - 3], radius=17, outline=rgba(hx("#F5C451")), width=5)
    # Top gem
    draw_star4(d, S * 0.5, 18, 12, 5, rgba(tint(p.secondary, 0.3)), rgba(hx("#8C5811")))
    return img.resize((64, 64), Image.LANCZOS)


def render_memory_token() -> Image.Image:
    S = 128
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    draw_glow_disc(img, 64, 64, 58, hx("#7DD3FC"), 145)
    d = ImageDraw.Draw(img)
    # Octahedral crystal facets
    top = (64, 10)
    bot = (64, 118)
    left = (22, 64)
    right = (106, 64)
    mid_l = (46, 56)
    mid_r = (82, 56)
    mid_b = (64, 78)
    # Facets
    d.polygon([top, left, mid_l], fill=rgba(hx("#BAE6FD")))
    d.polygon([top, mid_l, mid_r], fill=rgba(hx("#E0F2FE")))
    d.polygon([top, mid_r, right], fill=rgba(hx("#60A5FA")))
    d.polygon([left, bot, mid_b, mid_l], fill=rgba(hx("#6366F1")))
    d.polygon([mid_l, mid_b, mid_r], fill=rgba(hx("#A5B4FC")))
    d.polygon([right, mid_r, mid_b, bot], fill=rgba(hx("#4338CA")))
    # Crisp crystal rim
    d.polygon([top, right, bot, left], outline=rgba(hx("#1E1B4B")), width=4)
    d.line([top, mid_l, bot], fill=rgba(hx("#FFFFFF"), 180), width=2)
    d.line([top, mid_r, bot], fill=rgba(hx("#E0F2FE"), 150), width=2)
    d.line([left, mid_l, mid_r, right], fill=rgba(hx("#FFFFFF"), 200), width=2)
    # Specular star
    draw_star4(d, 48, 36, 15, 5, (255, 255, 255, 245))
    draw_star4(d, 94, 92, 10, 3, (224, 242, 254, 220))
    return img.resize((32, 32), Image.LANCZOS)


# ---------------------------------------------------------------------------
# 4. Character Stills (512x288, 3* and 6*)
# ---------------------------------------------------------------------------

def draw_motif_emblem(layer: Image.Image, motif: str, cx: float, cy: float, r: float, color: Color, alpha: int = 120) -> None:
    d = ImageDraw.Draw(layer)
    c = rgba(color, alpha)
    c2 = rgba(tint(color, 0.5), int(alpha * 0.85))
    if motif == "sword":
        d.polygon([(cx, cy - r), (cx + r * 0.14, cy + r * 0.35), (cx, cy + r * 0.48), (cx - r * 0.14, cy + r * 0.35)], fill=c)
        d.rectangle([cx - r * 0.45, cy + r * 0.32, cx + r * 0.45, cy + r * 0.44], fill=c2)
        d.rectangle([cx - r * 0.08, cy + r * 0.44, cx + r * 0.08, cy + r * 0.85], fill=c)
    elif motif == "spear":
        d.line([(cx - r * 0.6, cy + r * 0.7), (cx + r * 0.6, cy - r * 0.7)], fill=c, width=6)
        d.polygon([(cx + r * 0.75, cy - r * 0.85), (cx + r * 0.30, cy - r * 0.55), (cx + r * 0.55, cy - r * 0.30)], fill=c2)
    elif motif == "staff":
        d.line([(cx, cy - r * 0.55), (cx, cy + r * 0.9)], fill=c, width=6)
        d.ellipse([cx - r * 0.35, cy - r * 0.95, cx + r * 0.35, cy - r * 0.25], outline=c2, width=5)
        draw_star4(d, cx, cy - r * 0.6, r * 0.24, r * 0.09, c2)
    elif motif == "bow":
        d.arc([cx - r * 0.7, cy - r * 0.8, cx + r * 0.5, cy + r * 0.8], start=280, end=80, fill=c2, width=7)
        d.line([(cx - r * 0.05, cy - r * 0.78), (cx - r * 0.05, cy + r * 0.78)], fill=c, width=2)
        d.line([(cx - r * 0.5, cy), (cx + r * 0.75, cy)], fill=c2, width=4)
    elif motif == "ice":
        for k in range(6):
            ang = k * math.pi / 3.0
            d.line([(cx, cy), (cx + math.cos(ang) * r * 0.85, cy + math.sin(ang) * r * 0.85)], fill=c2, width=4)
        draw_star4(d, cx, cy, r * 0.45, r * 0.18, c)
    elif motif == "petal":
        for k in range(5):
            ang = k * 2 * math.pi / 5.0 - math.pi / 2
            px = cx + math.cos(ang) * r * 0.42
            py = cy + math.sin(ang) * r * 0.42
            d.ellipse([px - r * 0.28, py - r * 0.28, px + r * 0.28, py + r * 0.28], fill=c)
        d.ellipse([cx - r * 0.18, cy - r * 0.18, cx + r * 0.18, cy + r * 0.18], fill=c2)
    elif motif == "music":
        d.ellipse([cx - r * 0.45, cy + r * 0.2, cx - r * 0.05, cy + r * 0.55], fill=c2)
        d.ellipse([cx + r * 0.15, cy + r * 0.05, cx + r * 0.55, cy + r * 0.4], fill=c2)
        d.line([(cx - r * 0.08, cy + r * 0.35), (cx - r * 0.08, cy - r * 0.55), (cx + r * 0.52, cy - r * 0.70), (cx + r * 0.52, cy + r * 0.2)], fill=c2, width=6)
    elif motif == "shield":
        d.polygon([
            (cx, cy - r * 0.8), (cx + r * 0.65, cy - r * 0.45),
            (cx + r * 0.52, cy + r * 0.35), (cx, cy + r * 0.85),
            (cx - r * 0.52, cy + r * 0.35), (cx - r * 0.65, cy - r * 0.45),
        ], fill=c, outline=c2, width=5)
    elif motif == "flame":
        d.polygon([(cx, cy - r * 0.9), (cx + r * 0.55, cy + r * 0.2), (cx, cy + r * 0.8), (cx - r * 0.55, cy + r * 0.2)], fill=c)
        d.polygon([(cx, cy - r * 0.45), (cx + r * 0.28, cy + r * 0.25), (cx, cy + r * 0.58), (cx - r * 0.28, cy + r * 0.25)], fill=c2)
    else:
        draw_star4(d, cx, cy, r * 0.78, r * 0.28, c2)
        d.ellipse([cx - r * 0.48, cy - r * 0.48, cx + r * 0.48, cy + r * 0.48], outline=c, width=4)


def render_still(p: CharProfile, tier: int) -> Image.Image:
    W, H = 512, 288
    rng = random.Random(hash((p.cid, tier)) & 0xFFFFFFFF)

    if tier == 3:
        c_top = tint(p.primary, 0.42)
        c_bot = lerp_c(shade(p.primary, 0.52), p.outfit_trim, 0.45)
    else:
        c_top = lerp_c(p.primary, hx("#FFE680"), 0.30)
        c_bot = lerp_c(shade(p.hair_dark, 0.75), p.primary, 0.42)

    img = draw_gradient_bg(W, H, c_top, c_bot, diag=0.38)

    # Atmospheric diagonal light ribbons
    rib = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    rd = ImageDraw.Draw(rib)
    for k in range(4):
        y0 = 40 + k * 62
        rd.polygon(
            [(0, y0), (W, y0 - 75), (W, y0 - 45), (0, y0 + 28)],
            fill=rgba(tint(p.secondary, 0.45), 26 if tier == 3 else 42),
        )
    img.alpha_composite(rib)

    # Soft bokeh orbs
    bokeh = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    bd = ImageDraw.Draw(bokeh)
    for _ in range(18 if tier == 3 else 28):
        bx = rng.uniform(18, W - 18)
        by = rng.uniform(18, H - 18)
        br = rng.uniform(8, 36)
        ba = rng.randint(24, 72)
        bc = tint(p.secondary, 0.5) if rng.random() < 0.6 else tint(p.primary, 0.65)
        bd.ellipse([bx - br, by - br, bx + br, by + br], fill=rgba(bc, ba))
    img.alpha_composite(bokeh)

    # Left ornate magic crest + character motif silhouette
    crest = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    draw_magic_circle(crest, 145, 144, 102, (255, 255, 255), alpha=85 if tier == 3 else 135, width=2)
    if tier == 6:
        draw_magic_circle(crest, 326, 148, 126, hx("#FFF0B8"), alpha=125, width=2)
    draw_motif_emblem(crest, p.motif, 145, 144, 62, tint(p.secondary, 0.55), alpha=125 if tier == 3 else 175)
    img.alpha_composite(crest)

    # Soft radial spotlight behind character bust
    draw_glow_disc(img, 326, 148, 165, (255, 255, 255), 145 if tier == 3 else 195)
    if tier == 6:
        # Radiant golden wings behind 6* awakening bust
        wings = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        wd = ImageDraw.Draw(wings)
        for side in (-1, 1):
            for f in range(5):
                ang = (0.15 + f * 0.22) * side
                wx = 326 + side * (72 + f * 18)
                wy = 128 + f * 22
                pts = [
                    (326 + side * 32, 152 + f * 8),
                    (wx + side * 66, wy - 32 + f * 6),
                    (wx + side * 24, wy + 10 + f * 4),
                ]
                wd.polygon(pts, fill=rgba(hx("#FFF3BF"), 95 - f * 12), outline=rgba(hx("#F5C451"), 130))
        img.alpha_composite(wings)

    # Draw larger detailed chibi bust on right-center
    draw_chibi_character(img, p, cx=326, cy=146, scale=1.18, tier=tier, show_bust=True)

    # Foreground sparkles
    d = ImageDraw.Draw(img)
    sparkle_pts = [(56, 52, 10), (220, 68, 8), (92, 232, 11), (456, 58, 12), (442, 224, 9)]
    if tier == 6:
        sparkle_pts += [(255, 42, 11), (398, 38, 13), (185, 240, 10), (474, 142, 10)]
    for sx, sy, sr in sparkle_pts:
        draw_star4(d, sx, sy, sr, sr * 0.34, (255, 255, 240, 230))

    # Subtle Landsol gilded inner frame
    frame_c = hx("#FFF4CC") if tier == 3 else hx("#FFE066")
    d.rounded_rectangle([8, 8, W - 9, H - 9], radius=12, outline=rgba(frame_c, 165 if tier == 3 else 225), width=2 if tier == 3 else 3)
    d.rounded_rectangle([14, 14, W - 15, H - 15], radius=9, outline=rgba((255, 255, 255), 110), width=1)
    # Tier star badge at bottom-left
    stars = 3 if tier == 3 else 6
    for i in range(stars):
        sf = hx("#FF8AC6") if (tier == 6 and i == 5) else hx("#FFE066")
        draw_star5(d, 34 + i * 22, H - 30, 8, 3.6, rgba(sf), rgba(hx("#7C4A03")))

    return img


# ---------------------------------------------------------------------------
# 5. Skill Icons (64x64, 4x supersample = 256x256)
# ---------------------------------------------------------------------------

def render_skill_icon(p: CharProfile, glyph: str, tier_kind: str) -> Image.Image:
    S = 256
    # Background gradient tuned by tier_kind + character colors
    if tier_kind == "ub":
        bg_top = lerp_c(p.primary, hx("#FFE066"), 0.25)
        bg_bot = shade(p.primary, 0.38)
        frame_out, frame_in = hx("#EAB308"), hx("#FFF9DB")
    elif tier_kind == "ex":
        bg_top = lerp_c(p.outfit_trim, hx("#4338CA"), 0.35)
        bg_bot = shade(p.hair_dark, 0.55)
        frame_out, frame_in = hx("#94A3B8"), hx("#F1F5F9")
    elif tier_kind == "sp":
        bg_top = hx("#38BDF8")
        bg_bot = hx("#1E3A8A")
        frame_out, frame_in = hx("#7DD3FC"), hx("#FFFFFF")
    else:
        bg_top = tint(p.primary, 0.15)
        bg_bot = shade(p.primary, 0.48)
        frame_out, frame_in = hx("#CBD5E1"), hx("#FFFFFF")

    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    bg = draw_gradient_bg(S, S, bg_top, bg_bot, diag=0.35)
    mask = Image.new("L", (S, S), 0)
    ImageDraw.Draw(mask).rounded_rectangle([8, 8, S - 9, S - 9], radius=34, fill=255)
    img.paste(bg, (0, 0), mask)
    draw_glow_disc(img, 128, 128, 110, tint(p.secondary, 0.45), 145)

    if tier_kind == "ub":
        mc = Image.new("RGBA", (S, S), (0, 0, 0, 0))
        draw_magic_circle(mc, 128, 128, 88, (255, 250, 220), alpha=95, width=3)
        img.alpha_composite(mc)

    d = ImageDraw.Draw(img)
    hi = (255, 255, 255, 250)
    acc = rgba(tint(p.secondary, 0.25))
    mid = rgba(tint(p.primary, 0.35))
    dark = rgba(shade(p.hair_dark, 0.45))

    def thick_arc(bbox, start, end, col, w=16):
        d.arc(bbox, start=start, end=end, fill=col, width=w)

    # --- Draw distinct semantic skill emblem ---
    if glyph in ("wide_slash", "heavy_slash", "royal_slash", "princess_strike", "bunny_slash", "sound_slash", "counter_blade", "tenrou_sword", "tempest_blades", "flame_slash"):
        # Radiant slash arc + blade
        arc_c = rgba(hx("#FF7849")) if glyph == "flame_slash" else (rgba(hx("#FFE066")) if tier_kind == "ub" else acc)
        thick_arc([34, 34, 222, 222], 200, 355, dark, 28)
        thick_arc([34, 34, 222, 222], 202, 352, arc_c, 20)
        thick_arc([44, 44, 212, 212], 210, 345, hi, 10)
        # Diagonal sword
        d.polygon([(192, 56), (170, 106), (104, 172), (82, 150), (148, 84)], fill=hi, outline=dark, width=5)
        d.line([(68, 134), (120, 186)], fill=rgba(hx("#F5C451")), width=12)
        d.line([(86, 166), (56, 196)], fill=dark, width=12)
        if glyph in ("royal_slash", "tenrou_sword", "tempest_blades", "princess_strike"):
            draw_star4(d, 188, 66, 28, 10, hi)
        if glyph == "tempest_blades":
            thick_arc([56, 56, 200, 200], 20, 140, rgba(hx("#7DD3FC")), 14)
        if glyph == "sound_slash":
            d.ellipse([54, 170, 82, 194], fill=rgba(hx("#F472B6")), outline=hi, width=3)
    elif glyph in ("pierce_thrust", "triple_spear", "wind_thrust", "ice_lance"):
        c_tip = rgba(hx("#7CE8FF")) if glyph == "ice_lance" else hi
        offsets = [(-26, 26), (0, 0), (26, -26)] if glyph == "triple_spear" else [(0, 0)]
        for ox, oy in offsets:
            pts = [
                (198 + ox, 58 + oy),
                (156 + ox, 76 + oy),
                (166 + ox, 90 + oy),
                (66 + ox, 190 + oy),
                (80 + ox, 204 + oy),
                (180 + ox, 104 + oy),
                (194 + ox, 114 + oy),
            ]
            d.polygon(pts, fill=c_tip, outline=dark, width=5)
        draw_star4(d, 196, 62, 26, 9, hi)
    elif glyph in ("hammer_burst", "hammer_smash", "shock_strike"):
        # Bear hammer / shockwave mallet
        d.line([(72, 188), (150, 110)], fill=rgba(hx("#B45309")), width=18)
        d.rounded_rectangle([118, 46, 204, 134], radius=22, fill=rgba(hx("#F59E0B")), outline=dark, width=7)
        d.rounded_rectangle([130, 58, 192, 122], radius=14, fill=rgba(hx("#FFE4B5")))
        thick_arc([42, 42, 214, 214], 15, 165, hi, 12)
        draw_star4(d, 186, 68, 22, 8, hi)
    elif glyph in ("cat_rush", "cat_paw", "combo_strike", "hop_strike"):
        # Paw / triple claw slash
        for k in (-1, 0, 1):
            ox = k * 34
            d.polygon([(74 + ox, 196), (112 + ox, 118), (146 + ox, 56), (130 + ox, 134)], fill=hi, outline=dark, width=5)
        if glyph in ("cat_paw", "cat_rush"):
            d.ellipse([96, 136, 160, 192], fill=rgba(hx("#FF85A2")), outline=dark, width=5)
            for px, py in ((86, 116), (114, 102), (142, 102), (170, 116)):
                d.ellipse([px - 12, py - 12, px + 12, py + 12], fill=rgba(hx("#FF85A2")), outline=dark, width=4)
    elif glyph in ("arrow_rain", "pierce_arrow", "focus_eye"):
        if glyph == "focus_eye":
            d.ellipse([48, 86, 208, 170], fill=hi, outline=dark, width=7)
            d.ellipse([98, 98, 158, 158], fill=rgba(hx("#F59E0B")), outline=dark, width=5)
            d.ellipse([116, 116, 140, 140], fill=dark)
            draw_star4(d, 128, 128, 18, 6, hi)
        else:
            arrows = [(-38, -22), (0, 0), (38, 22)] if glyph == "arrow_rain" else [(0, 0)]
            for ox, oy in arrows:
                d.line([(62 + ox, 188 + oy), (186 + ox, 64 + oy)], fill=rgba(hx("#FFE066")), width=12)
                d.polygon([(204 + ox, 46 + oy), (160 + ox, 58 + oy), (192 + ox, 90 + oy)], fill=hi, outline=dark, width=5)
                d.polygon([(52 + ox, 198 + oy), (82 + ox, 192 + oy), (58 + ox, 168 + oy)], fill=rgba(hx("#FF6B6B")))
    elif glyph in ("lightning_orb", "dark_burst", "cosmic_beam", "mana_boost"):
        if glyph == "cosmic_beam":
            d.polygon([(40, 208), (198, 42), (216, 62), (62, 222)], fill=rgba(hx("#7DD3FC")), outline=dark, width=5)
            d.line([(50, 212), (206, 52)], fill=hi, width=14)
            draw_star4(d, 178, 80, 44, 15, hi)
        elif glyph == "mana_boost":
            draw_star4(d, 128, 128, 72, 26, rgba(hx("#93C5FD")), dark)
            draw_star4(d, 128, 128, 44, 16, hi)
            d.polygon([(128, 38), (156, 72), (100, 72)], fill=rgba(hx("#FFE066")), outline=dark, width=4)
        else:
            d.ellipse([68, 68, 188, 188], fill=rgba(hx("#7E22CE") if glyph == "dark_burst" else hx("#38BDF8")), outline=dark, width=7)
            d.ellipse([86, 86, 170, 170], fill=rgba(hx("#E9D5FF") if glyph == "dark_burst" else hx("#E0F2FE")))
            d.line([(138, 46), (108, 126), (144, 126), (114, 208)], fill=rgba(hx("#FFE066")), width=12)
    elif glyph in ("aurora_heal", "music_heal", "lunch_heal", "holy_heal", "maid_heal", "petal_heal", "petal_shot"):
        # Soft heart/petal/cross recovery emblem
        for k in range(5):
            ang = k * 2 * math.pi / 5.0 - math.pi / 2
            px = 128 + math.cos(ang) * 44
            py = 128 + math.sin(ang) * 44
            pc = rgba(hx("#F9A8D4")) if "petal" in glyph else (rgba(hx("#86EFAC")) if glyph in ("aurora_heal", "maid_heal", "music_heal") else rgba(hx("#FDE68A")))
            d.ellipse([px - 32, py - 32, px + 32, py + 32], fill=pc, outline=dark, width=5)
        d.ellipse([96, 96, 160, 160], fill=hi, outline=dark, width=5)
        # Healing plus sign
        d.rectangle([120, 106, 136, 150], fill=rgba(hx("#10B981") if glyph != "petal_shot" else hx("#EC4899")))
        d.rectangle([106, 120, 150, 136], fill=rgba(hx("#10B981") if glyph != "petal_shot" else hx("#EC4899")))
    elif glyph in ("holy_shield", "petal_shield", "bell_shield", "holy_smite"):
        d.polygon([(128, 44), (194, 76), (182, 158), (128, 210), (74, 158), (62, 76)], fill=rgba(hx("#FDE68A")), outline=dark, width=7)
        d.polygon([(128, 62), (176, 86), (166, 150), (128, 190), (90, 150), (80, 86)], fill=hi)
        draw_star4(d, 128, 122, 34, 12, rgba(p.primary))
    elif glyph in ("speed_wing", "wind_cyclone", "wind_storm", "wind_burst"):
        for r_ring, start_a in ((78, 30), (54, 120), (32, 210)):
            thick_arc([128 - r_ring, 128 - r_ring, 128 + r_ring, 128 + r_ring], start_a, start_a + 240, hi if r_ring == 54 else acc, 14)
        draw_star4(d, 128, 128, 22, 8, hi)
    elif glyph in ("charge_burst", "aura_buff", "cheer_star", "stage_encore", "music_buff", "spirit_lullaby"):
        if glyph in ("music_buff", "spirit_lullaby", "stage_encore"):
            d.ellipse([66, 152, 110, 190], fill=hi, outline=dark, width=5)
            d.ellipse([142, 132, 186, 170], fill=hi, outline=dark, width=5)
            d.line([(106, 168), (106, 72), (182, 54), (182, 148)], fill=hi, width=14)
            draw_star5(d, 128, 118, 28, 12, rgba(hx("#FFE066")), dark)
        else:
            d.polygon([(142, 38), (74, 138), (126, 138), (112, 218), (184, 116), (132, 116)], fill=rgba(hx("#FFE066")), outline=dark, width=6)
            draw_star4(d, 128, 128, 32, 11, hi)
    elif glyph in ("armor_break", "taunt_break"):
        d.polygon([(128, 46), (190, 78), (176, 160), (128, 206), (80, 160), (66, 78)], fill=rgba(hx("#94A3B8")), outline=dark, width=7)
        # Lightning crack splitting the shield
        d.line([(134, 48), (114, 112), (144, 132), (120, 204)], fill=rgba(hx("#EF4444")), width=12)
        d.line([(134, 48), (114, 112), (144, 132), (120, 204)], fill=hi, width=4)
    elif glyph in ("bomb_blast", "ink_splash", "water_orb"):
        if glyph == "bomb_blast":
            d.ellipse([66, 84, 182, 200], fill=rgba(hx("#334155")), outline=dark, width=7)
            d.ellipse([86, 102, 114, 130], fill=rgba(hx("#94A3B8")))
            d.arc([132, 42, 198, 96], start=180, end=330, fill=rgba(hx("#F59E0B")), width=10)
            draw_star5(d, 194, 56, 24, 10, rgba(hx("#FFE066")), rgba(hx("#EF4444")))
        else:
            c_orb = rgba(hx("#1E293B")) if glyph == "ink_splash" else rgba(hx("#38BDF8"))
            d.ellipse([68, 68, 188, 188], fill=c_orb, outline=dark, width=7)
            d.ellipse([90, 90, 126, 126], fill=hi)
            for bx, by in ((56, 84), (198, 96), (186, 192), (72, 196)):
                d.ellipse([bx - 12, by - 12, bx + 12, by + 12], fill=c_orb, outline=dark, width=4)
    elif glyph in ("bell_shock", "bell_ring"):
        d.pieslice([68, 56, 188, 184], start=180, end=360, fill=rgba(hx("#FACC15")), outline=dark, width=7)
        d.polygon([(68, 120), (54, 174), (202, 174), (188, 120)], fill=rgba(hx("#FACC15")), outline=dark, width=7)
        d.ellipse([112, 166, 144, 198], fill=rgba(hx("#B45309")), outline=dark, width=5)
        thick_arc([42, 42, 214, 214], 150, 210, hi, 10)
        thick_arc([42, 42, 214, 214], 330, 30, hi, 10)
    elif glyph in ("phoenix_flame",):
        # Sweeping fiery wings + central ember
        for side in (-1, 1):
            pts = [
                (128, 162),
                (128 + side * 86, 68),
                (128 + side * 66, 134),
                (128 + side * 84, 166),
                (128 + side * 24, 186),
            ]
            d.polygon(pts, fill=rgba(hx("#FF5E2B")), outline=dark, width=6)
        d.polygon([(128, 52), (160, 136), (128, 200), (96, 136)], fill=rgba(hx("#FFE066")), outline=dark, width=5)
        draw_star4(d, 128, 124, 24, 9, hi)
    elif glyph in ("ice_dragon_ub", "ice_dragon_mark", "ice_boots", "frozen_lake"):
        # Crisp 6-pointed frost crystal / dragon sigil
        for k in range(6):
            ang = k * math.pi / 3.0
            x2 = 128 + math.cos(ang) * 76
            y2 = 128 + math.sin(ang) * 76
            d.line([(128, 128), (x2, y2)], fill=dark, width=16)
            d.line([(128, 128), (x2, y2)], fill=rgba(hx("#7DD3FC")), width=10)
            d.line([(128, 128), (x2, y2)], fill=hi, width=4)
        d.polygon([
            (128, 76), (172, 102), (172, 154), (128, 180), (84, 154), (84, 102)
        ], fill=rgba(hx("#38BDF8")), outline=hi, width=6)
        draw_star4(d, 128, 128, 30, 11, hi)
    elif glyph in ("thread_cage", "thread_bind", "spiral_net"):
        for r_ring in (76, 52, 28):
            d.ellipse([128 - r_ring, 128 - r_ring, 128 + r_ring, 128 + r_ring], outline=rgba(hx("#F5D0FE")), width=6)
        for k in range(6):
            ang = k * math.pi / 3.0 + 0.25
            d.line([(128 - math.cos(ang) * 82, 128 - math.sin(ang) * 82),
                    (128 + math.cos(ang) * 82, 128 + math.sin(ang) * 82)], fill=hi, width=5)
        draw_star4(d, 128, 128, 26, 9, rgba(hx("#E879F9")), hi)
    else:
        # EX Passive Emblem: ornate diamond badge + central rising chevron / star
        d.polygon([(128, 44), (212, 128), (128, 212), (44, 128)], fill=mid, outline=dark, width=7)
        d.polygon([(128, 62), (194, 128), (128, 194), (62, 128)], outline=hi, width=5)
        if glyph == "ex_shield":
            d.polygon([(128, 84), (166, 104), (158, 152), (128, 176), (98, 152), (90, 104)], fill=hi, outline=dark, width=4)
        elif glyph == "ex_magic":
            draw_star4(d, 128, 128, 46, 16, hi, dark)
        elif glyph == "ex_leaf":
            d.ellipse([96, 86, 160, 170], fill=rgba(hx("#6EE7B7")), outline=dark, width=5)
            d.line([(128, 86), (128, 174)], fill=hi, width=5)
        elif glyph == "ex_ice":
            for k in range(6):
                ang = k * math.pi / 3.0
                d.line([(128, 128), (128 + math.cos(ang) * 44, 128 + math.sin(ang) * 44)], fill=hi, width=7)
        else:
            # Rising power chevron
            d.polygon([(128, 76), (176, 134), (152, 134), (152, 174), (104, 174), (104, 134), (80, 134)], fill=hi, outline=dark, width=5)

    # Outer ornate border
    d.rounded_rectangle([8, 8, S - 9, S - 9], radius=34, outline=rgba(shade(frame_out, 0.45)), width=12)
    d.rounded_rectangle([12, 12, S - 13, S - 13], radius=30, outline=rgba(frame_out), width=7)
    d.rounded_rectangle([19, 19, S - 20, S - 20], radius=24, outline=rgba(frame_in, 220), width=3)
    if tier_kind == "ub":
        for cx_s, cy_s in ((24, 24), (S - 25, 24), (24, S - 25), (S - 25, S - 25)):
            draw_star4(d, cx_s, cy_s, 14, 5, (255, 252, 220, 245))

    return img.resize((64, 64), Image.LANCZOS)


# ---------------------------------------------------------------------------
# 6. Hand-Crafted 16x16 Pixel Mob Effect Icons (28 generic + 2 markers)
# ---------------------------------------------------------------------------

def pixel_sprite(grid: List[str], palette: Dict[str, RGBA]) -> Image.Image:
    assert len(grid) == 16 and all(len(row) == 16 for row in grid), "grid must be 16x16"
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    for y, row in enumerate(grid):
        for x, ch in enumerate(row):
            if ch != "." and ch in palette:
                px[x, y] = palette[ch]
    return img


def build_mob_effect_sprites() -> Dict[str, Image.Image]:
    # Reusable crisp 16x16 templates colored cleanly per mechanic
    SWORD_UP = [
        "...........KKK..",
        "..........KWWK..",
        ".........KWWGK..",
        "........KWWGK...",
        "....K..KWWGK....",
        "...KAKKWWGK.....",
        "..KAAKWWGK......",
        "...KAKWGK.......",
        "....KBGK..KK....",
        "...KBBK..KAAK...",
        "..KBBK...KAAK...",
        ".KBBK.....KK....",
        ".KKK............",
        "................",
        "................",
        "................",
    ]
    AURA_SWORD = [
        ".....KKKKKK.....",
        "...KKGGGGGGKK...",
        "..KGG..KK..GGK..",
        ".KG...KWWK...GK.",
        ".KG...KWWK...GK.",
        "KG....KWWK....GK",
        "KG....KWWK....GK",
        "KG...KWWWWK...GK",
        "KG..KBBBBBBK..GK",
        "KG....KBBK....GK",
        ".KG...KBBK...GK.",
        ".KG...KBBK...GK.",
        "..KGG..KK..GGK..",
        "...KKGGGGGGKK...",
        ".....KKKKKK.....",
        "................",
    ]
    STAFF_AURA = [
        ".....KKKKKK.....",
        "...KKGGGGGGKK...",
        "..KGG.KKKK.GGK..",
        ".KG..KWWWWK..GK.",
        ".KG..KWAWWK..GK.",
        "KG...KWWWWK...GK",
        "KG....KKKK....GK",
        "KG.....KBBK...GK",
        "KG.....KBBK...GK",
        "KG.....KBBK...GK",
        ".KG....KBBK..GK.",
        ".KG....KBBK..GK.",
        "..KGG..KKKKGGK..",
        "...KKGGGGGGKK...",
        ".....KKKKKK.....",
        "................",
    ]
    SHIELD_GRID = [
        ".....KKKKKK.....",
        "...KKGGGGGGKK...",
        "..KGGWWWWWGGK...",
        "..KGWAAAAAAGK...",
        "..KGWAAWAAAGK...",
        "..KGWAAWAAAGK...",
        "..KGWAAWAAAGK...",
        "..KGAAWWWAAAK...",
        "...KGAAAAAAGK...",
        "...KGGAAAAGGK...",
        "....KGAAAAGK....",
        ".....KGAAGK.....",
        "......KGGK......",
        ".......KK.......",
        "................",
        "................",
    ]
    BROKEN_SHIELD = [
        ".....KKKKKK.....",
        "...KKGGGGGGKK...",
        "..KGGWWKWWGGK...",
        "..KGAAAKAAAGK...",
        "..KGAAKAAAAGK...",
        "..KGAAAKAAAGK...",
        "..KGAAKAAAAGK...",
        "..KGAAAKAAAGK...",
        "...KGAAKAAAGK...",
        "...KGGAKAGGK....",
        "....KGAKAGK.....",
        ".....KGAGK......",
        "......KGGK......",
        ".......KK.......",
        "................",
        "................",
    ]
    WING_GRID = [
        ".........KKKK...",
        ".......KKWWWK...",
        "......KWWWWGK...",
        "....KKWWGGGGK...",
        "...KWWWWGGGK....",
        "..KWWWGGGGK.....",
        ".KWWWGGKK.......",
        ".KWWGGK..KK.....",
        ".KWGGK..KAAK....",
        "..KGGK.KAAAAK...",
        "...KK..KAAK.....",
        ".......KAAK.....",
        ".......KKKK.....",
        "................",
        "................",
        "................",
    ]
    BOLT_GRID = [
        ".......KKKKK....",
        "......KWWWWK....",
        ".....KWWGGK.....",
        "....KWWGGK......",
        "...KWWGGKKKK....",
        "..KWWGGGGGGK....",
        "..KKKKKKKKGK....",
        ".......KGGK.....",
        "......KGGK......",
        ".....KGGK.......",
        "....KGGK........",
        "...KGGK.........",
        "...KKK..........",
        "................",
        "................",
        "................",
    ]
    HEART_GRID = [
        "................",
        "..KKKK....KKKK..",
        ".KWWWWK..KGGGGK.",
        "KWWGGGGKKGGGGGGK",
        "KWGGGGGGGGGGGGGK",
        "KGGGGGGWWGGGGGGK",
        "KGGGGGWWWWGGGGGK",
        "KGGGGGGWWGGGGGGK",
        ".KGGGGGGGGGGGGK.",
        "..KGGGGGGGGGGK..",
        "...KGGGGGGGGK...",
        "....KGGGGGGK....",
        ".....KGGGGK.....",
        "......KGGK......",
        ".......KK.......",
        "................",
    ]
    STAR_GRID = [
        ".......KK.......",
        "......KWWK......",
        "......KWGK......",
        ".....KWWGGK.....",
        ".KKKKWWGGGGKKKK.",
        "KWWWWWWWWGGGGGGK",
        ".KKWWGGGGGGGGKK.",
        "...KGGGGGGGGK...",
        "...KGGGAAGGK....",
        "..KGGGAKKAGGK...",
        "..KGGK....KGGK..",
        ".KGGK......KGGK.",
        ".KKK........KKK.",
        "................",
        "................",
        "................",
    ]
    SWIRL_GRID = [
        "....KKKKKKKK....",
        "..KKGGGGGGGGKK..",
        ".KGGKKKKKKKKGGK.",
        ".KGK..KKKK..KGK.",
        "KGK..KWWWWK..KGK",
        "KGK.KWKKKKWK.KGK",
        "KGK.KWKGGKWK.KGK",
        "KGK.KWKGGKWK.KGK",
        "KGK..KWWWWK..KGK",
        ".KGK..KKKK..KGK.",
        ".KGGKKKKKKKKGGK.",
        "..KKGGGGGGGGKK..",
        "....KKKKKKKK....",
        "................",
        "................",
        "................",
    ]
    HORN_GRID = [
        ".........KKKK...",
        "........KWWWWK..",
        ".......KWWGGGK..",
        "......KWWGGGGK..",
        ".....KWWGGGGGK..",
        "....KWWGGGGGGK..",
        "...KWWGGGGGGGK..",
        "..KWWGGKKKKKK...",
        ".KWWGGK.........",
        ".KWGKK...KK.....",
        "..KK....KAAK....",
        ".......KAAAAK...",
        "........KKKK....",
        "................",
        "................",
        "................",
    ]
    TEAPOT_GRID = [
        "......KKKK......",
        ".....KWWWWK.....",
        "....KKKKKKKK....",
        "...KWWWWWWWWK...",
        ".KKWGGGGGGGGWKK.",
        "KWWGGGGGGGGGGWWK",
        "K.KGGWWGGWWGGK.K",
        "K.KGGGGGGGGGGK.K",
        ".KKGGGGGGGGGGKK.",
        "..KGGGGGGGGGGK..",
        "...KGGGGGGGGK...",
        "....KKKKKKKK....",
        "................",
        "................",
        "................",
        "................",
    ]
    DRAGON_MARK = [
        ".......KK.......",
        "......KWWK......",
        "....KKWGGWKK....",
        "...KWWGGGGWWK...",
        "..KWGKWWWWKGWK..",
        ".KWGKWWAAWWKGWK.",
        "KWWGWAAAAAAWGWWK",
        "KGGGWAAWWAAWGGGK",
        "KGGGWAAWWAAWGGGK",
        "KWWGWAAAAAAWGWWK",
        ".KWGKWWAAWWKGWK.",
        "..KWGKWWWWKGWK..",
        "...KWWGGGGWWK...",
        "....KKWGGWKK....",
        "......KWWK......",
        ".......KK.......",
    ]
    SPIRIT_GRID = [
        ".....KKKKKK.....",
        "...KKWWWWWWKK...",
        "..KWWGGGGGGWWK..",
        ".KWGWWWWWWWWGWK.",
        ".KGWWKWWWWKWWGK.",
        "KGGWWKWWWWKWWGGK",
        "KGGWWWWWWWWWWGGK",
        ".KGGWWAAAAWWGGK.",
        "..KGGWWWWWWGGK..",
        "...KGGGGGGGGK...",
        "....KGGGGGGK....",
        "...KWWGGGGWWK...",
        "..KWWK.KK.KWWK..",
        "...KK......KK...",
        "................",
        "................",
    ]

    K = (24, 22, 36, 255)
    W = (255, 255, 255, 255)

    def pal(g: str, a: str, b: str = "#B45309") -> Dict[str, RGBA]:
        return {"K": K, "W": W, "G": rgba(hx(g)), "A": rgba(hx(a)), "B": rgba(hx(b))}

    return {
        "attack_buff": pixel_sprite(SWORD_UP, pal("#FF6B6B", "#FFE066", "#B45309")),
        "attack_area": pixel_sprite(AURA_SWORD, pal("#FF7849", "#FFE066", "#D97706")),
        "magic_attack_area": pixel_sprite(STAFF_AURA, pal("#C084FC", "#7DD3FC", "#6D28D9")),
        "phys_defence": pixel_sprite(SHIELD_GRID, pal("#60A5FA", "#3B82F6")),
        "phys_defence_flat": pixel_sprite(SHIELD_GRID, pal("#F59E0B", "#B45309")),
        "magic_defence": pixel_sprite(SHIELD_GRID, pal("#A855F7", "#7E22CE")),
        "defence_down": pixel_sprite(BROKEN_SHIELD, pal("#EF4444", "#991B1B")),
        "magic_defence_down": pixel_sprite(BROKEN_SHIELD, pal("#C084FC", "#6B21A8")),
        "shield": pixel_sprite(SHIELD_GRID, pal("#FFE066", "#38BDF8")),
        "phys_immunity": pixel_sprite(SHIELD_GRID, pal("#FEF08A", "#F59E0B")),
        "control_immunity": pixel_sprite(SWIRL_GRID, pal("#FFE066", "#FDE68A")),
        "haste": pixel_sprite(WING_GRID, pal("#5EEAD4", "#FFE066")),
        "charge_rate": pixel_sprite(BOLT_GRID, pal("#38BDF8", "#FFE066")),
        "charge_regen": pixel_sprite(BOLT_GRID, pal("#60A5FA", "#34D399")),
        "charge_counter": pixel_sprite(STAR_GRID, pal("#60A5FA", "#FFE066")),
        "transfer_charge": pixel_sprite(BOLT_GRID, pal("#FDE047", "#38BDF8")),
        "crit_chance_up": pixel_sprite(STAR_GRID, pal("#FACC15", "#F97316")),
        "crit_chance_down": pixel_sprite(STAR_GRID, pal("#94A3B8", "#475569")),
        "crit_damage_up": pixel_sprite(STAR_GRID, pal("#FF5C77", "#FFE066")),
        "crit_damage_down": pixel_sprite(STAR_GRID, pal("#64748B", "#334155")),
        "regen_self": pixel_sprite(HEART_GRID, pal("#34D399", "#A7F3D0")),
        "regen_area": pixel_sprite(HEART_GRID, pal("#4ADE80", "#FDE68A")),
        "transfer_heal": pixel_sprite(HEART_GRID, pal("#F472B6", "#86EFAC")),
        "taunt": pixel_sprite(HORN_GRID, pal("#EF4444", "#FFE066")),
        "panic": pixel_sprite(SWIRL_GRID, pal("#A855F7", "#F43F5E")),
        "wind_blade": pixel_sprite(WING_GRID, pal("#34D399", "#6EE7B7")),
        "tea_pot": pixel_sprite(TEAPOT_GRID, pal("#7DD3FC", "#FFE066")),
        "marker_125": pixel_sprite(STAR_GRID, pal("#FF4757", "#FFD166")),
        "counter": pixel_sprite(DRAGON_MARK, pal("#6BE2FF", "#38BDF8")),
        "spirit": pixel_sprite(SPIRIT_GRID, pal("#6EE7B7", "#FDE68A")),
    }


# ---------------------------------------------------------------------------
# 7. UI Assets: book_panel.png (48x48), ub_gauge_track/fill.png (256x24)
# ---------------------------------------------------------------------------

def render_book_panel() -> Image.Image:
    """48x48 nine-slice Landsol gilded cream frame strictly matching CornerCutout tables."""
    # Exact transparent runs from CornerCutout.java
    tl_runs = [7, 5, 4, 4, 2, 2, 1, 1, 1, 1, 1, 1, 1, 1, 0, 0]
    tr_runs = [6, 5, 4, 4, 2, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0, 0]
    bl_runs = [6, 5, 4, 4, 2, 1, 1, 1, 1, 1, 1, 1, 1, 0, 0, 0]
    br_runs = [5, 5, 5, 2, 1, 1, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0]

    img = Image.new("RGBA", (48, 48), (0, 0, 0, 0))
    px = img.load()

    dark_gold = hx("#7A5218")
    gold = hx("#D6A23E")
    bright_gold = hx("#F7DA82")
    cream = hx("#FAF3E0")
    cream_inner = hx("#FFFDF7")

    def corner_inside(x: int, y: int) -> Tuple[bool, int]:
        """Returns (is_inside, dist_from_outer_edge) for 48x48 panel."""
        if x < 16 and y < 16:
            run = tl_runs[y]
            if x < run:
                return False, 0
            return True, min(x - run, y)
        if x >= 32 and y < 16:
            rx = 47 - x
            run = tr_runs[y]
            if rx < run:
                return False, 0
            return True, min(rx - run, y)
        if x < 16 and y >= 32:
            ry = 47 - y
            run = bl_runs[ry]
            if x < run:
                return False, 0
            return True, min(x - run, ry)
        if x >= 32 and y >= 32:
            rx = 47 - x
            ry = 47 - y
            run = br_runs[ry]
            if rx < run:
                return False, 0
            return True, min(rx - run, ry)
        # Edge or center cell
        return True, min(x, 47 - x, y, 47 - y)

    for y in range(48):
        for x in range(48):
            inside, dist = corner_inside(x, y)
            if not inside:
                px[x, y] = (0, 0, 0, 0)
                continue
            # Also check 4-neighbor distance to transparent outside for crisp curved rim
            is_outer_rim = (dist == 0)
            if not is_outer_rim:
                for nx, ny in ((x - 1, y), (x + 1, y), (x, y - 1), (x, y + 1)):
                    if 0 <= nx < 48 and 0 <= ny < 48:
                        in2, _ = corner_inside(nx, ny)
                        if not in2:
                            is_outer_rim = True
                            break
            if is_outer_rim:
                px[x, y] = rgba(dark_gold)
            elif dist == 1:
                px[x, y] = rgba(gold)
            elif dist == 2:
                px[x, y] = rgba(bright_gold)
            elif dist == 3:
                px[x, y] = rgba(gold)
            elif dist == 4:
                px[x, y] = rgba(cream)
            else:
                px[x, y] = rgba(cream_inner if dist >= 6 else cream)

    # Subtle filigree dots in the 4 corners
    for cx_d, cy_d in ((6, 6), (41, 6), (6, 41), (41, 41)):
        px[cx_d, cy_d] = rgba(gold)
    return img


def render_ub_gauges() -> Tuple[Image.Image, Image.Image]:
    W, H = 256, 24
    # Shared capsule silhouette mask
    mask = Image.new("L", (W, H), 0)
    ImageDraw.Draw(mask).rounded_rectangle([1, 2, W - 2, H - 3], radius=10, fill=255)

    # Track: deep navy metallic trough with gold rim
    track = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    t_bg = draw_gradient_bg(W, H, hx("#14213D"), hx("#25375C"), diag=0.05)
    track.paste(t_bg, (0, 0), mask)
    td = ImageDraw.Draw(track)
    td.rounded_rectangle([1, 2, W - 2, H - 3], radius=10, outline=rgba(hx("#8C621C")), width=2)
    td.rounded_rectangle([3, 4, W - 4, H - 5], radius=8, outline=rgba(hx("#E0B85A"), 190), width=1)
    # Subtle segment ticks
    for x in range(32, W - 16, 32):
        td.line([(x, 6), (x, H - 7)], fill=(255, 255, 255, 28), width=1)

    # Fill: radiant azure -> sky -> gold bar sharing exact capsule silhouette
    fill = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    px = fill.load()
    mpx = mask.load()
    for y in range(H):
        # Vertical glossy highlight profile
        vy = (y - 2) / max(1, H - 5)
        gloss = 0.45 * math.exp(-((vy - 0.25) / 0.22) ** 2)
        for x in range(W):
            if mpx[x, y] == 0:
                continue
            tx = x / max(1, W - 1)
            if tx < 0.55:
                base = lerp_c(hx("#2563EB"), hx("#38BDF8"), tx / 0.55)
            else:
                base = lerp_c(hx("#38BDF8"), hx("#FDE047"), (tx - 0.55) / 0.45)
            c = tint(base, gloss)
            px[x, y] = (c[0], c[1], c[2], mpx[x, y])
    fd = ImageDraw.Draw(fill)
    fd.rounded_rectangle([1, 2, W - 2, H - 3], radius=10, outline=rgba(hx("#FFF5C0"), 215), width=1)
    return track, fill


# ---------------------------------------------------------------------------
# 8. UB Particle Strips (ub_mote 384x64 [6 cells], ub_spark 640x64 [10 cells])
# ---------------------------------------------------------------------------

def apply_soft_cell_fade(cell: Image.Image) -> Image.Image:
    """Guarantees ring 0 alpha == 0 and rings 1..2 alpha <= 16 (UbParticleAtlasTest contract)."""
    px = cell.load()
    w, h = cell.size
    for y in range(h):
        for x in range(w):
            d_edge = min(x, w - 1 - x, y, h - 1 - y)
            r, g, b, a = px[x, y]
            if d_edge == 0:
                a = 0
            elif d_edge == 1:
                a = min(a, 6)
            elif d_edge == 2:
                a = min(a, 14)
            elif d_edge < 7:
                t = (d_edge - 2) / 5.0
                a = int(a * (t * t * (3 - 2 * t)))
            px[x, y] = (r, g, b, a)
    return cell


def render_ub_mote_strip() -> Image.Image:
    TILE = 64
    CELLS = 6
    strip = Image.new("RGBA", (TILE * CELLS, TILE), (0, 0, 0, 0))
    for i in range(CELLS):
        cell = Image.new("RGBA", (TILE, TILE), (0, 0, 0, 0))
        cx, cy = 32.0, 32.0
        px = cell.load()
        for y in range(TILE):
            for x in range(TILE):
                dx, dy = (x - cx) / 26.0, (y - cy) / 26.0
                r = math.hypot(dx, dy)
                if i == 0:  # Soft luminous orb
                    val = math.exp(-(r * r) * 3.8)
                elif i == 1:  # Crisp 4-point star mote
                    star = math.exp(-abs(dx) * 9.0) * math.exp(-abs(dy) * 2.2) + math.exp(-abs(dy) * 9.0) * math.exp(-abs(dx) * 2.2)
                    val = min(1.0, math.exp(-(r * r) * 5.5) + star * 0.65)
                elif i == 2:  # Diamond crystal mote
                    d1 = abs(dx) + abs(dy)
                    val = max(0.0, 1.0 - d1 * 1.25) ** 1.6
                elif i == 3:  # Glowing ring mote
                    ring = math.exp(-((r - 0.52) / 0.16) ** 2)
                    core = 0.55 * math.exp(-(r * r) * 6.0)
                    val = min(1.0, ring * 0.85 + core)
                elif i == 4:  # Diagonal soft petal
                    u = (dx * 0.7 + dy * 0.7) * 1.3
                    v = (-dx * 0.7 + dy * 0.7) * 2.1
                    val = math.exp(-(u * u + v * v) * 2.6)
                else:  # 6-ray star dust
                    ang = math.atan2(dy, dx)
                    rays = (0.5 + 0.5 * math.cos(ang * 6.0)) ** 3
                    val = min(1.0, math.exp(-(r * r) * 4.5) * (0.55 + 0.65 * rays))
                a = int(max(0, min(255, val * 250)))
                px[x, y] = (255, 255, 255, a)
        apply_soft_cell_fade(cell)
        strip.paste(cell, (i * TILE, 0))
    return strip


def render_ub_spark_strip() -> Image.Image:
    TILE = 64
    CELLS = 10
    strip = Image.new("RGBA", (TILE * CELLS, TILE), (0, 0, 0, 0))
    for i in range(CELLS):
        cell = Image.new("RGBA", (TILE, TILE), (0, 0, 0, 0))
        cx, cy = 32.0, 32.0
        px = cell.load()
        phase = i / (CELLS - 1)  # 0..1 animation progression
        rot = phase * math.pi * 0.45
        ca, sa = math.cos(rot), math.sin(rot)
        spread = 0.55 + 0.45 * math.sin(phase * math.pi)
        for y in range(TILE):
            for x in range(TILE):
                dx0, dy0 = (x - cx) / 26.0, (y - cy) / 26.0
                dx = dx0 * ca - dy0 * sa
                dy = dx0 * sa + dy0 * ca
                r = math.hypot(dx, dy)
                ang = math.atan2(dy, dx)
                # Sharp anime sparkle flare + evolving secondary spikes
                cross = (
                    math.exp(-abs(dx) * 11.0) * math.exp(-abs(dy) * (1.8 / spread))
                    + math.exp(-abs(dy) * 11.0) * math.exp(-abs(dx) * (1.8 / spread))
                )
                rays8 = (0.5 + 0.5 * math.cos(ang * 8.0)) ** 5 * math.exp(-r * 2.2)
                core = math.exp(-(r * r) * (6.0 - 2.0 * spread))
                ring = 0.45 * math.exp(-((r - (0.25 + 0.55 * phase)) / 0.10) ** 2) * (1.0 - 0.5 * phase)
                val = min(1.0, core * 0.95 + cross * 0.85 + rays8 * 0.45 + ring)
                a = int(max(0, min(255, val * 255)))
                px[x, y] = (255, 255, 255, a)
        apply_soft_cell_fade(cell)
        strip.paste(cell, (i * TILE, 0))
    return strip


# ---------------------------------------------------------------------------
# Main entry
# ---------------------------------------------------------------------------

def main() -> int:
    counts = {
        "portraits": 0,
        "stills": 0,
        "cards": 0,
        "skillicons_builtin": 0,
        "skillicons_main": 0,
        "mob_effects_generic": 0,
        "mob_effects_markers": 0,
        "mob_effects_skills": 0,
        "ui": 0,
        "particles": 0,
    }

    # 1. Character portraits, cards & stills -> builtin_resources
    portraits_3: Dict[str, Image.Image] = {}
    for cid, prof in sorted(PROFILES.items()):
        p1 = render_portrait(prof, 1)
        p3 = render_portrait(prof, 3)
        p6 = render_portrait(prof, 6)
        portraits_3[cid] = p3
        save_png(p3, os.path.join(BUILTIN_TEX, "gui", "portrait", f"{cid}.png"))
        save_png(p1, os.path.join(BUILTIN_TEX, "gui", "portrait", f"{cid}_1.png"))
        save_png(p3, os.path.join(BUILTIN_TEX, "gui", "portrait", f"{cid}_3.png"))
        save_png(p6, os.path.join(BUILTIN_TEX, "gui", "portrait", f"{cid}_6.png"))
        counts["portraits"] += 4

        card = render_character_card(prof, p3)
        save_png(card, os.path.join(BUILTIN_TEX, "item", f"card_{cid}.png"))
        counts["cards"] += 1

        s3 = render_still(prof, 3)
        s6 = render_still(prof, 6)
        save_png(s3, os.path.join(BUILTIN_TEX, "gui", "still", f"{cid}_3.png"))
        save_png(s6, os.path.join(BUILTIN_TEX, "gui", "still", f"{cid}_6.png"))
        counts["stills"] += 2

    save_png(render_blank_card(), os.path.join(BUILTIN_TEX, "item", "character_card.png"))
    save_png(render_memory_token(), os.path.join(BUILTIN_TEX, "item", "memory_token.png"))
    counts["cards"] += 2

    # 2. Skill icons (64x64) -> builtin_resources (88) + sheffy_sp1 in main resources (1)
    skill_icons_64: Dict[str, Image.Image] = {}
    for stem, (glyph, tier_kind) in sorted(SKILL_GLYPHS.items()):
        cid = stem.split("_")[0]
        prof = PROFILES[cid]
        icon = render_skill_icon(prof, glyph, tier_kind)
        skill_icons_64[stem] = icon
        if stem == "sheffy_sp1":
            save_png(icon, os.path.join(MAIN_TEX, "gui", "skillicon", f"{stem}.png"))
            counts["skillicons_main"] += 1
        else:
            save_png(icon, os.path.join(BUILTIN_TEX, "gui", "skillicon", f"{stem}.png"))
            counts["skillicons_builtin"] += 1

    # Also render Muimi's special blade skills into main skillicon & mob_effect/skill
    muimi_sp1_64 = render_skill_icon(PROFILES["muimi"], "tenrou_sword", "sp")
    muimi_sp2_64 = render_skill_icon(PROFILES["muimi"], "wind_storm", "sp")
    save_png(muimi_sp1_64, os.path.join(MAIN_TEX, "gui", "skillicon", "muimi_sp1.png"))
    save_png(muimi_sp2_64, os.path.join(MAIN_TEX, "gui", "skillicon", "muimi_sp2.png"))
    counts["skillicons_main"] += 2

    # 3. Map every character's skill tag -> its 64x64 icon, then write 91 16x16 mob_effect/skill sprites
    skill_tag_to_icon: Dict[Tuple[str, str], Image.Image] = {}
    for cid in sorted(PROFILES.keys()):
        char_json_path = os.path.join(CHAR_DIR, f"{cid}.json")
        data = json.load(open(char_json_path, encoding="utf-8"))
        # UB
        ub_icon_stem = os.path.splitext(os.path.basename(data.get("ub", {}).get("icon", f"{cid}_ub.png")))[0]
        skill_tag_to_icon[(cid, "ub")] = skill_icons_64[ub_icon_stem]
        for sk in data.get("affection", {}).get("skills", []):
            tag = sk["skill"]
            ic_path = sk.get("icon", "")
            if ic_path:
                stem = os.path.splitext(os.path.basename(ic_path))[0]
                if stem in skill_icons_64:
                    skill_tag_to_icon[(cid, tag)] = skill_icons_64[stem]
    skill_tag_to_icon[("sheffy", "sp1")] = skill_icons_64["sheffy_sp1"]
    skill_tag_to_icon[("muimi", "sp1")] = muimi_sp1_64
    skill_tag_to_icon[("muimi", "sp2")] = muimi_sp2_64

    manifest = json.load(open(SKILL_MANIFEST, encoding="utf-8"))
    for entry in manifest["types"]:
        ns_cid = entry["character"]
        ns, cid = ns_cid.split(":")
        sk = entry["skill"]
        src_64 = skill_tag_to_icon.get((cid, sk)) or skill_icons_64.get(f"{cid}_ub")
        icon_16 = src_64.resize((16, 16), Image.LANCZOS)
        out_path = os.path.join(MAIN_TEX, "mob_effect", "skill", ns, cid, f"{sk}.png")
        save_png(icon_16, out_path)
        counts["mob_effects_skills"] += 1

    # 4. Generic & marker mob_effect sprites (16x16 pixel art)
    sprites = build_mob_effect_sprites()
    for name, img in sorted(sprites.items()):
        if name in ("counter", "spirit"):
            save_png(img, os.path.join(BUILTIN_TEX, "mob_effect", f"{name}.png"))
            counts["mob_effects_markers"] += 1
        else:
            save_png(img, os.path.join(MAIN_TEX, "mob_effect", f"{name}.png"))
            counts["mob_effects_generic"] += 1

    # 5. UI assets -> builtin_resources
    save_png(render_book_panel(), os.path.join(BUILTIN_TEX, "gui", "book_panel.png"))
    track, fill = render_ub_gauges()
    save_png(track, os.path.join(BUILTIN_TEX, "gui", "ub_gauge_track.png"))
    save_png(fill, os.path.join(BUILTIN_TEX, "gui", "ub_gauge_fill.png"))
    counts["ui"] += 3

    # 6. UB particle atlases -> builtin_resources
    save_png(render_ub_mote_strip(), os.path.join(BUILTIN_TEX, "particle", "ub_mote.png"))
    save_png(render_ub_spark_strip(), os.path.join(BUILTIN_TEX, "particle", "ub_spark.png"))
    counts["particles"] += 2

    total = sum(counts.values())
    print("Generated original built-in textures:", json.dumps(counts, indent=2))
    print(f"Total generated PNGs: {total}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

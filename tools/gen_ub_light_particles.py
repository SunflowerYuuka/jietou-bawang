#!/usr/bin/env python3
"""
Generate assets/astrum/textures/particle/ub_light.png (512x64 = 8 cells of 64x64).

Every cell uses pure white RGB (255, 255, 255) with crisp anti-aliased alpha so
UbLightParticle can tint it cleanly into any character's anime light palette at
FULL_BRIGHT lighting without colour muddiness or square edges.

Cells:
  0: ORB      - soft luminous light core
  1: STAR4    - crisp 4-point Japanese anime cross-star flare
  2: STREAK   - sleek tapered light lance / beam needle
  3: CRESCENT - razor-sharp curved crescent sword slash
  4: RING     - thin glowing halo ring
  5: DIAMOND  - crisp 4-sided crystal / prism glint
  6: PETAL    - soft luminous blossom petal / light feather
  7: FLARE    - 8-ray radiant impact starburst
"""

import math
import os
import struct
import zlib

TILE = 64
CELLS = 8
WIDTH = TILE * CELLS
HEIGHT = TILE

OUT_PATH = os.path.join(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
    "src", "main", "resources", "assets", "astrum", "textures", "particle", "ub_light.png",
)


def clamp(v: float, lo: float = 0.0, hi: float = 1.0) -> float:
    return lo if v < lo else (hi if v > hi else v)


def smoothstep(e0: float, e1: float, x: float) -> float:
    t = clamp((x - e0) / (e1 - e0))
    return t * t * (3.0 - 2.0 * t)


def border_fade(px: int, py: int) -> float:
    """Strictly 0 on outer ring (0, 63), soft ramp across rings 1..5."""
    d = min(px, py, TILE - 1 - px, TILE - 1 - py)
    if d <= 0:
        return 0.0
    if d == 1:
        return 0.03
    if d == 2:
        return 0.08
    return smoothstep(1.5, 6.0, float(d))


def cell_orb(nx: float, ny: float) -> float:
    r = math.hypot(nx, ny)
    core = math.exp(-(r * r) / 0.11)
    halo = 0.72 * math.exp(-(r * r) / 0.34)
    edge = 1.0 - smoothstep(0.68, 0.94, r)
    return clamp((core + halo) * edge)


def cell_star4(nx: float, ny: float) -> float:
    r = math.hypot(nx, ny)
    ax, ay = abs(nx), abs(ny)
    # Bold, crisp 4-point Japanese anime cross-star flare
    h_ray = math.exp(-ay / (0.075 + 0.045 * ax)) * (1.0 - smoothstep(0.22, 0.94, ax))
    v_ray = math.exp(-ax / (0.075 + 0.045 * ay)) * (1.0 - smoothstep(0.22, 0.94, ay))
    d1 = abs(nx + ny) * 0.7071
    d2 = abs(nx - ny) * 0.7071
    diag = 0.45 * (
        math.exp(-d1 / 0.075) * (1.0 - smoothstep(0.10, 0.52, d2))
        + math.exp(-d2 / 0.075) * (1.0 - smoothstep(0.10, 0.52, d1))
    )
    core = math.exp(-(r * r) / 0.075)
    return clamp(max(h_ray, v_ray, core, diag))


def cell_streak(nx: float, ny: float) -> float:
    # Sleek high-visibility tapered light lance
    ax, ay = abs(nx), abs(ny)
    width = 0.22 * max(0.0, 1.0 - (ax / 0.93) ** 1.5)
    if width <= 1e-4:
        return 0.0
    t = ay / width
    core = math.exp(-(t * t) * 1.45)
    len_fade = 1.0 - smoothstep(0.65, 0.93, ax)
    return clamp(core * len_fade)


def cell_crescent(nx: float, ny: float) -> float:
    # Bold curved anime slash blade with glowing outer edge
    r_outer = math.hypot(nx, ny + 0.04)
    r_inner = math.hypot(nx, ny + 0.36)
    outer_mask = 1.0 - smoothstep(0.76, 0.89, r_outer)
    inner_cut = smoothstep(0.54, 0.74, r_inner)
    tip_mask = smoothstep(-0.36, 0.14, -ny)
    blade = outer_mask * inner_cut * tip_mask
    rim = math.exp(-((r_outer - 0.74) ** 2) / 0.008) * inner_cut * tip_mask
    return clamp(blade * 0.95 + rim * 0.55)


def cell_ring(nx: float, ny: float) -> float:
    r = math.hypot(nx, ny)
    # Visible glowing halo ring with soft bloom
    ring = math.exp(-((r - 0.70) ** 2) / 0.011)
    soft = 0.36 * math.exp(-((r - 0.70) ** 2) / 0.042)
    return clamp(ring + soft)


def cell_diamond(nx: float, ny: float) -> float:
    # Crisp faceted luminous crystal
    d = abs(nx) * 1.30 + abs(ny) * 0.90
    body = 1.0 - smoothstep(0.66, 0.86, d)
    core = math.exp(-(d * d) / 0.20)
    return clamp(body * 0.75 + core * 0.65)


def cell_petal(nx: float, ny: float) -> float:
    # Bright luminous sakura petal / light feather
    ca, sa = math.cos(0.35), math.sin(0.35)
    rx = nx * ca - ny * sa
    ry = nx * sa + ny * ca
    pinch = 1.0 + 0.40 * ry
    u = rx / max(0.38, 0.52 * pinch)
    v = ry / 0.80
    d = math.hypot(u, v)
    body = 1.0 - smoothstep(0.74, 0.96, d)
    notch = 1.0 - 0.40 * math.exp(-((rx / 0.14) ** 2 + ((ry + 0.74) / 0.16) ** 2))
    core = 0.48 * math.exp(-(d * d) / 0.26)
    return clamp((body * 0.88 + core) * notch)


def cell_flare(nx: float, ny: float) -> float:
    r = math.hypot(nx, ny)
    ang = math.atan2(ny, nx)
    rays = (0.5 + 0.5 * math.cos(ang * 8.0)) ** 2.6
    ray_glow = rays * (1.0 - smoothstep(0.12, 0.94, r)) * 0.92
    core = math.exp(-(r * r) / 0.095)
    halo = 0.52 * math.exp(-(r * r) / 0.28) * (1.0 - smoothstep(0.55, 0.94, r))
    return clamp(max(core, ray_glow) + halo * 0.55)


GENERATORS = [
    cell_orb,
    cell_star4,
    cell_streak,
    cell_crescent,
    cell_ring,
    cell_diamond,
    cell_petal,
    cell_flare,
]


def write_png_rgba(path: str, w: int, h: int, rows: list[bytes]) -> None:
    def chunk(tag: bytes, data: bytes) -> bytes:
        crc = zlib.crc32(tag + data) & 0xFFFFFFFF
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", crc)

    raw = b"".join(b"\x00" + row for row in rows)
    ihdr = struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)
    png = (
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", ihdr)
        + chunk(b"IDAT", zlib.compress(raw, level=9))
        + chunk(b"IEND", b"")
    )
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(png)


def main() -> None:
    rows: list[bytes] = []
    max_ring1 = 0
    max_ring2 = 0
    peaks = [0] * CELLS

    for py in range(HEIGHT):
        row = bytearray(WIDTH * 4)
        ny = (py + 0.5) / TILE * 2.0 - 1.0
        for cell, fn in enumerate(GENERATORS):
            for px in range(TILE):
                nx = (px + 0.5) / TILE * 2.0 - 1.0
                a = clamp(fn(nx, ny) * border_fade(px, py))
                ai = int(round(a * 255.0))
                if ai > peaks[cell]:
                    peaks[cell] = ai
                d = min(px, py, TILE - 1 - px, TILE - 1 - py)
                if d == 1 and ai > max_ring1:
                    max_ring1 = ai
                if d == 2 and ai > max_ring2:
                    max_ring2 = ai
                idx = (cell * TILE + px) * 4
                row[idx] = 255
                row[idx + 1] = 255
                row[idx + 2] = 255
                row[idx + 3] = ai
        rows.append(bytes(row))

    write_png_rgba(OUT_PATH, WIDTH, HEIGHT, rows)
    print(f"Wrote {OUT_PATH} ({WIDTH}x{HEIGHT}, {CELLS} cells)")
    print(f"  ring1 max alpha={max_ring1}, ring2 max alpha={max_ring2}, cell peaks={peaks}")


if __name__ == "__main__":
    main()

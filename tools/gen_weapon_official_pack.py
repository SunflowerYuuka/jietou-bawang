"""Extracts official PCR unique equipment icons into companion resource packs (astrum-assets.zip style).

Never overwrites the self-generated built-in textures in ``src/main/resources/``. Instead, reads
``icon_equipment_<eid>.png`` from the local unpacked PCR art directory, resamples cleanly to 64x64
RGBA in memory, and writes:

1. ``build/astrum-weapons-assets.zip`` — standalone official signature-weapon icon resource pack
   (``pack_format: 34``) that overrides ``assets/astrum/textures/item/weapon/<id>.png``.
2. Optionally merges the 22 official weapon textures into an existing ``astrum-assets.zip`` via
   ``--merge-into <path>`` so players already using ``astrum-assets.zip`` get official weapon icons
   automatically without installing a second resource pack.
"""

from __future__ import annotations

import argparse
import io
import json
import os
import sys
import zipfile
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
PACK_FORMAT = 34
ICON_SIZE = 64

# Character id -> official PCR unique equipment 1 icon id (verified against master_cn.db)
OFFICIAL_WEAPON_ICONS: dict[str, int] = {
    "ayane": 130231,
    "chika": 130421,
    "christina": 130711,
    "djeeta": 130571,
    "hiyori": 130011,
    "kokkoro": 130591,
    "kurumi": 130211,
    "kyaru": 130601,
    "kyoka": 130361,
    "mimi": 130201,
    "misogi": 130041,
    "muimi": 130611,
    "nozomi": 130291,
    "pecorine": 130581,
    "rei": 130031,
    "rino": 130111,
    "saren": 130281,
    "sheffy": 130641,
    "shizuru": 130491,
    "suzume": 130251,
    "tsumugi": 130541,
    "yui": 130021,
}


def default_source() -> Path:
    dump_root = Path(os.environ.get("ASTRUM_DUMP", str(ROOT.parent)))
    return dump_root / "assets" / "pcr" / "extracted" / "图片"


def render_official_png(src_path: Path) -> bytes:
    with Image.open(src_path) as im:
        rgba = im.convert("RGBA")
        resized = rgba.resize((ICON_SIZE, ICON_SIZE), Image.LANCZOS)
        buf = io.BytesIO()
        resized.save(buf, format="PNG", optimize=True)
        return buf.getvalue()


def collect_weapon_entries(source_dir: Path) -> dict[str, bytes]:
    entries: dict[str, bytes] = {}
    for cid, eid in sorted(OFFICIAL_WEAPON_ICONS.items()):
        src = source_dir / f"icon_equipment_{eid}.png"
        if not src.is_file():
            raise SystemExit(f"missing official weapon icon: {src}")
        arc = f"assets/astrum/textures/item/weapon/{cid}.png"
        entries[arc] = render_official_png(src)
    return entries


def write_standalone(out_path: Path, entries: dict[str, bytes]) -> int:
    out_path.parent.mkdir(parents=True, exist_ok=True)
    mcmeta = json.dumps(
        {
            "pack": {
                "pack_format": PACK_FORMAT,
                "description": "Astrum 官方专武图标资源包（覆盖内置自绘武器贴图）。 / Astrum official PCR unique weapon icons.",
            }
        },
        indent=2,
        ensure_ascii=False,
    )
    with zipfile.ZipFile(out_path, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
        zf.writestr("pack.mcmeta", mcmeta)
        for arc, data in entries.items():
            zf.writestr(arc, data)
    return out_path.stat().st_size


def merge_into_zip(base_zip: Path, out_zip: Path, entries: dict[str, bytes]) -> int:
    if not base_zip.is_file():
        raise SystemExit(f"base asset pack not found for merge: {base_zip}")
    out_zip.parent.mkdir(parents=True, exist_ok=True)
    tmp_zip = out_zip.with_suffix(".zip.tmp")
    with zipfile.ZipFile(base_zip, "r") as zin, zipfile.ZipFile(
        tmp_zip, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9
    ) as zout:
        for item in zin.infolist():
            if item.filename in entries:
                continue
            zout.writestr(item, zin.read(item.filename))
        for arc, data in entries.items():
            zout.writestr(arc, data)
    tmp_zip.replace(out_zip)
    return out_zip.stat().st_size


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=default_source(), help="unpacked PCR image dir")
    parser.add_argument("--out", type=Path, default=ROOT / "build" / "astrum-weapons-assets.zip",
                        help="standalone weapon official art pack path")
    parser.add_argument("--merge-base", type=Path, default=None,
                        help="existing astrum-assets.zip to merge official weapon icons into")
    parser.add_argument("--merge-out", type=Path, default=ROOT / "build" / "astrum-assets.zip",
                        help="output path for merged astrum-assets.zip")
    args = parser.parse_args(argv)

    entries = collect_weapon_entries(args.source)
    standalone_bytes = write_standalone(args.out, entries)
    print(f"wrote {args.out} ({len(entries)} official weapon icons, {standalone_bytes} B)")

    if args.merge_base is not None:
        merged_bytes = merge_into_zip(args.merge_base, args.merge_out, entries)
        print(f"merged {len(entries)} weapon icons into {args.merge_out} ({merged_bytes} B)")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

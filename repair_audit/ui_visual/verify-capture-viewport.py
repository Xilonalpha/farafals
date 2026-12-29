#!/usr/bin/env python3
"""Verify the actual screenshot dimensions against the requested 160 dpi viewport."""
import argparse
import math
from pathlib import Path
import re
import struct


def verify(stage, width, height, layout, font):
    expected = (height, width) if layout == "landscape" else (width, height)
    if not (0 < width < height and math.isfinite(font) and font > 0):
        raise ValueError("Invalid requested viewport")
    receipts = {}
    for number, line in enumerate((stage / "capture-geometry.tsv").read_text(encoding="utf-8").splitlines(), 1):
        try:
            name, w, h, orientation, font_value, device_locale, app_locale = line.split("\t")
            size = int(w), int(h)
            scale = float(font_value)
        except ValueError as exc:
            raise ValueError(f"Malformed capture receipt at row {number}") from exc
        if not re.fullmatch(r"[a-z0-9][a-z0-9_-]*", name) or not device_locale or app_locale not in {"ro", "en", "it", "de"}:
            raise ValueError(f"Invalid capture identity at row {number}")
        if size != expected or orientation != layout or not math.isfinite(scale) or abs(scale - font) >= 0.02:
            raise ValueError(f"{name}: expected {expected} {layout} at {font}, received {size} {orientation} at {scale}")
        receipt = (size, orientation, scale, device_locale, app_locale)
        if name in receipts and receipts[name] != receipt:
            raise ValueError(f"{name}: inconsistent repeated capture receipt")
        receipts[name] = receipt

    images = {path.stem: path for path in stage.glob("*.png")}
    if not receipts or receipts.keys() != images.keys():
        raise ValueError(f"Incomplete capture evidence: missing PNG {sorted(receipts.keys() - images.keys())}, "
                         f"missing receipt {sorted(images.keys() - receipts.keys())}")
    for name, image in images.items():
        with image.open("rb") as stream:
            header = stream.read(24)
        if (len(header) != 24 or header[:16] != b"\x89PNG\r\n\x1a\n\x00\x00\x00\x0dIHDR"
                or struct.unpack(">II", header[16:]) != expected):
            raise ValueError(f"{name}: PNG header does not match the requested viewport")
    return len(images)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("stage", type=Path)
    parser.add_argument("width", type=int)
    parser.add_argument("height", type=int)
    parser.add_argument("layout", choices=("portrait", "landscape"))
    parser.add_argument("font", type=float)
    args = parser.parse_args()
    try:
        count = verify(args.stage, args.width, args.height, args.layout, args.font)
    except (OSError, ValueError) as exc:
        parser.exit(1, f"Viewport verification failed: {exc}\n")
    print(f"{count} PNG/receipt pairs match the requested viewport; legibility not assessed.")


if __name__ == "__main__":
    main()

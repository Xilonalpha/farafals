#!/usr/bin/env python3
"""Build a reviewer packet from one existing Android visual CI artifact.

Only screenshot pairs matching identical geometry and effective locale enter the
packet. Visible rectangles are geometric metadata, not visual pass verdicts.
A reviewer must independently confirm equal UI/data states and legibility.
"""
import argparse
import csv
import html
import re
import struct
import zipfile
from pathlib import Path


def load_unique_rows(archive, name, key_columns, fields):
    if name not in archive.namelist():
        return {}, set()
    rows, conflict = {}, set()
    for line in archive.read(name).decode().splitlines():
        row = tuple(line.split("\t"))
        if len(row) != fields:
            raise ValueError(f"{name}: malformed row")
        key = row[:key_columns]
        if key in rows and rows[key] != row[key_columns:]:
            conflict.add(key)
        rows[key] = row[key_columns:]
    return rows, conflict


def dimensions(payload):
    if payload[:8] != b"\x89PNG\r\n\x1a\n" or payload[12:16] != b"IHDR":
        raise ValueError("not a PNG")
    return struct.unpack(">II", payload[16:24])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("artifact", type=Path)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    ids = ("before", "after")
    figures = []
    with zipfile.ZipFile(args.artifact) as archive:
        geometry, geometry_conflict, bounds, bounds_conflict = {}, {}, {}, {}
        commits = {}
        for stage in ids:
            commits[stage] = archive.read(f"{stage}/commit.txt").decode().strip()
            if not re.fullmatch(r"[a-f0-9]{40}", commits[stage]):
                raise ValueError(f"unverified {stage} commit")
            geometry[stage], geometry_conflict[stage] = load_unique_rows(
                archive, f"{stage}/capture-geometry.tsv", 1, 7
            )
            bounds[stage], bounds_conflict[stage] = load_unique_rows(
                archive, f"{stage}/ergonomic-visible-bounds.tsv", 2, 6
            )
        if commits["before"] == commits["after"]:
            raise ValueError("a paired audit needs two distinct commits")
        cols = ["capture", "geometry_receipt", "state_and_legibility"]
        with (args.out / "review.tsv").open("w", newline="") as stream:
            out = csv.writer(stream, delimiter="\t")
            out.writerow(cols)
            for key in sorted(geometry["before"].keys() | geometry["after"].keys()):
                capture, = key
                if not re.fullmatch(r"[a-z0-9][a-z0-9_-]*", capture):
                    raise ValueError("unexpected capture name")
                left, right = (geometry[stage].get(key) for stage in ids)
                if (left is None or right is None or left != right
                        or any(key in geometry_conflict[stage] for stage in ids)):
                    out.writerow((capture, "MISSING_OR_INCOMPATIBLE", "NOT_REVIEWED"))
                    continue
                names = [f"{stage}/{capture}.png" for stage in ids]
                if not all(name in archive.namelist() for name in names):
                    out.writerow((capture, "MISSING_IMAGE", "NOT_REVIEWED"))
                    continue
                payloads = [archive.read(name) for name in names]
                if any(dimensions(p) != (int(left[0]), int(left[1])) for p in payloads):
                    out.writerow((capture, "PNG_GEOMETRY_MISMATCH", "NOT_REVIEWED"))
                    continue
                for name, payload in zip(names, payloads):
                    destination = args.out / name
                    destination.parent.mkdir(exist_ok=True)
                    destination.write_bytes(payload)
                out.writerow((capture, "CONFIGURATION_MATCH", "NOT_REVIEWED"))
                annotations = []
                for item in sorted(bounds["before"].keys() & bounds["after"].keys()):
                    if item[0] != capture or any(item in bounds_conflict[stage] for stage in ids):
                        continue
                    a, b = [tuple(float(x) for x in bounds[stage][item]) for stage in ids]
                    annotations.append(
                        f"{item[1]}: {a[2]:.1f}×{a[3]:.1f} → {b[2]:.1f}×{b[3]:.1f} dp visible"
                    )
                figures.append((capture, names, left, annotations))
    with (args.out / "compare.html").open("w") as stream:
        stream.write(
            "<!doctype html><meta charset=utf-8><title>SINTESYS • paired visual review</title>"
            "<style>body{font:16px sans-serif;max-width:1700px;margin:auto;padding:16px}"
            "section{border-bottom:1px solid #999;padding:12px 0}"
            ".pair{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:16px}"
            "img{max-width:100%;height:auto}figure{margin:0}</style>"
            "<h1>SINTESYS: emulator comparison</h1>"
            f"<p>{commits['before']} → {commits['after']}</p>"
            "<p>Geometry matched. UI/data state equivalence, typography, clipping, "
            "density and control usability still require manual review.</p>"
        )
        for name, images, geo, annotations in figures:
            stream.write(f"<section><h2>{html.escape(name)}</h2>")
            stream.write(f"<p>{html.escape(' | '.join(geo))}</p>")
            if annotations:
                stream.write(f"<p>{html.escape('; '.join(annotations))}</p>")
            stream.write("<div class=pair>")
            for stage, image in zip(ids, images):
                stream.write(f'<figure><figcaption>{stage}</figcaption>'
                             f'<img loading=lazy src="{html.escape(image, quote=True)}" '
                             f'alt="{html.escape(name, quote=True)} {stage}"></figure>')
            stream.write("</div></section>")
    print(f"{len(figures)} same-configuration pairs; 0 admitted as manually reviewed")


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Deterministic per-file inventory; machine leads are not semantic audit verdicts."""
import argparse
import csv
import hashlib
import json
import re
from pathlib import Path

RULES = {
    "declared_constant": r"\b(?:const\s+val|val\s+\w*(?:MAX|MIN|LIMIT|CAP|THRESHOLD|WINDOW|BUDGET|TIMEOUT|CADENCE|HORIZON)[\w]*)\b",
    "numeric_literal": r"(?<![\w.])(?:0[xX][\da-fA-F_]+|\d[\d_]*(?:\.\d[\d_]*)?(?:[eE][+-]?\d[\d_]*)?)(?:[fFLuU]+)?\b",
    "range_or_clamp": r"\b(?:coerce(?:In|AtLeast|AtMost)|until|downTo)\b|\.\.<|(?<!\.)\.\.(?!\.)",
    "truncation_or_pagination": r"\b(?:take|takeLast|drop|dropLast|subList|chunked|windowed|maxLines|pageSize|pageNum|pageIndex|pageToken|nextPage|PAGE_SIZE|hasMore|offset|limit|LIMIT|OFFSET|TOP)\b",
    "selection_or_validation": r"\b(?:filter\w*|require\w*|check\w*|isFinite|distinctBy|takeIf|takeUnless)\s*\(",
    "transport_or_lifecycle": r"\b(?:withTimeout\w*|connectTimeout|readTimeout|writeTimeout|callTimeout|setBackoffCriteria|setRequires\w+|retry\w*|isLowRamDevice|lowMemory|availableBytes|memoryClass|setExpedited|onTimeout|resume\w*|checkpoint\w*|onStopped)\b",
    "control_flow_cut": r"\b(?:break|continue|return@\w+|cancel\w*|throw)\b",
}
PATTERNS = {key: re.compile(value, re.I) for key, value in RULES.items()}
COMMENT = re.compile(r'""".*?"""|"(?:\\.|[^"\\])*"|\'/\'|/\*.*?\*/|//[^\n]*', re.S)
FIELDS = ("file", "line", "kinds", "value_candidates", "excerpt", "review_state")


def preserve_lines(source: str) -> str:
    # Preserve string contents (SQL/ADQL, query parameters, provenance, fixed counts)
    # while erasing comments without changing offsets or line numbering.
    def blank(match: re.Match[str]) -> str:
        value = match.group()
        if value.startswith(("/*", "//")):
            return re.sub(r"[^\n]", " ", value)
        return value
    return COMMENT.sub(blank, source)


REGISTERS = (
    "repair_audit/limitations/operations.tsv",
    "repair_audit/limitations/science.tsv",
    "repair_audit/planet_hunter/HUNTER_LIMIT_REGISTER.tsv",
    "repair_audit/catalog_limits/limits.tsv",
    "repair_audit/roman/LIMITATIONS.tsv",
    "repair_audit/final_release/EXPORT_STORAGE_LIMITS.tsv",
)
REVIEWED_FIELDS = ("register", "file", "baseline_line", "value", "rationale", "impact", "action")


def merge_registers(root: Path, output: Path) -> int:
    result = []
    for name in REGISTERS:
        with (root / name).open(encoding="utf-8", newline="") as handle:
            for row in csv.DictReader(handle, dialect="excel-tab"):
                normalized = {
                    "register": name, "file": row.get("file") or row.get("source_path"),
                    "baseline_line": row.get("line") or row.get("line_at_b8d3af0") or row.get("baseline_line"),
                    "value": row.get("value"), "rationale": row.get("rationale") or row.get("justification"),
                    "impact": row.get("impact"), "action": row.get("action"),
                }
                if not all(normalized.values()):
                    raise ValueError(f"Incomplete reviewed row in {name}: {row}")
                result.append(normalized)
    with (output / "reviewed-limits.tsv").open("w", encoding="utf-8", newline="") as handle:
        writer = csv.DictWriter(handle, fieldnames=REVIEWED_FIELDS, dialect="excel-tab", lineterminator="\n")
        writer.writeheader()
        writer.writerows(result)
    return len(result)


SEMANTIC_FIELDS = ("file", "sha256", "invariant_checked", "evidence", "unresolved")


def read_semantic_receipts(root: Path, ledger: Path) -> dict:
    """Receipt rows describe scoped human review, never a proof of whole-file correctness."""
    entries = {}
    if not ledger.is_file():
        return entries
    with ledger.open(encoding="utf-8", newline="") as handle:
        reader = csv.DictReader(handle, dialect="excel-tab")
        if tuple(reader.fieldnames or ()) != SEMANTIC_FIELDS:
            raise ValueError("Invalid semantic receipt schema")
        for row in reader:
            name = row["file"]
            p = Path(name)
            if (not all(row.get(k, "").strip() for k in SEMANTIC_FIELDS) or p.is_absolute() or
                    ".." in p.parts or p.suffix != ".kt" or not name.startswith("app/src/main/") or
                    not re.fullmatch(r"[a-f0-9]{64}", row["sha256"]) or name in entries):
                raise ValueError(f"Invalid or duplicate semantic receipt: {name}")
            artifact = Path(row["evidence"].split("#", 1)[0])
            if artifact.is_absolute() or ".." in artifact.parts or not (root / artifact).is_file():
                raise ValueError(f"Missing or out-of-project evidence for {name}")
            entries[name] = row
    return entries


def file_review_index(manifest: dict, output: Path, receipts: dict | None = None) -> None:
    """Map reviewed findings to each file, without promoting a partial review to full."""
    by_file = {}
    with (output / "reviewed-limits.tsv").open(encoding="utf-8", newline="") as handle:
        for row in csv.DictReader(handle, dialect="excel-tab"):
            by_file.setdefault(row["file"], []).append(row)
    receipts = receipts or {}
    keys = ("file", "sha256", "lines", "candidate_lines", "reviewed_rows", "evidence_registers", "state",
            "semantic_state", "invariant_checked", "semantic_evidence", "semantic_unresolved")
    with (output / "file-review-index.tsv").open("w", encoding="utf-8", newline="") as handle:
        writer = csv.DictWriter(handle, fieldnames=keys, dialect="excel-tab", lineterminator="\n")
        writer.writeheader()
        for item in manifest["file_manifest"]:
            reviewed = by_file.get(item["file"], [])
            receipt = receipts.get(item["file"], {})
            current = receipt.get("sha256") == item["sha256"]
            semantic = ("SCOPED_REVIEW_EXACT_BYTES" if current else "STALE_REVIEW_NOT_CURRENT"
                        if receipt else "NO_SCOPED_SEMANTIC_REVIEW")
            writer.writerow({**item, "reviewed_rows": len(reviewed),
                             "evidence_registers": ",".join(sorted({row["register"] for row in reviewed})),
                             "state": "REVIEWED_FINDINGS_ONLY" if reviewed else "SOURCE_INVENTORY_ONLY",
                             "semantic_state": semantic,
                             "invariant_checked": receipt.get("invariant_checked", "") if current else "",
                             "semantic_evidence": receipt.get("evidence", "") if current else "",
                             "semantic_unresolved": receipt.get("unresolved", "") if current else ""})


def scan(root: Path, output: Path) -> dict:
    output.mkdir(parents=True, exist_ok=True)
    stats, counts = [], {key: 0 for key in RULES}
    scope = sorted((root / "app/src/main").rglob("*.kt"))
    candidates = 0
    with (output / "source-candidates.tsv").open("w", encoding="utf-8", newline="") as out:
        writer = csv.DictWriter(out, fieldnames=FIELDS, dialect="excel-tab", lineterminator="\n")
        writer.writeheader()
        for path in scope:
            raw = path.read_bytes()
            source = raw.decode("utf-8")
            relative = path.relative_to(root).as_posix()
            hits = 0
            for line, contents in enumerate(preserve_lines(source).splitlines(), 1):
                matched = [name for name, regex in PATTERNS.items() if regex.search(contents)]
                if not matched:
                    continue
                numbers = list(dict.fromkeys(PATTERNS["numeric_literal"].findall(contents)))
                for key in matched:
                    counts[key] += 1
                hits += 1
                writer.writerow(dict(file=relative, line=line, kinds=",".join(matched),
                                     value_candidates=",".join(numbers), excerpt=contents.strip(),
                                     review_state="MACHINE_CANDIDATE_NOT_REVIEWED"))
            candidates += hits
            stats.append({"file": relative, "sha256": hashlib.sha256(raw).hexdigest(),
                          "lines": len(source.splitlines()), "candidate_lines": hits})
    manifest = {"scope": "all app/src/main/**/*.kt, source only", "files": len(scope),
                "lines": sum(item["lines"] for item in stats), "candidate_lines": candidates,
                "counts": counts, "file_manifest": stats,
                "limitations": ["Heuristic text scanner, not a Kotlin AST or a full behavioral proof.",
                                "Externally imposed API limits and runtime values require separate protocol review."]}
    (output / "inventory.json").write_text(json.dumps(manifest, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    return manifest


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[2])
    parser.add_argument("--out", type=Path, required=True)
    arguments = parser.parse_args()
    root = arguments.root.resolve()
    result = scan(root, arguments.out)
    result["reviewed_rows"] = merge_registers(root, arguments.out)
    receipts = read_semantic_receipts(root, root / "repair_audit/limitations/semantic-receipts.tsv")
    file_review_index(result, arguments.out, receipts)
    current = sum(receipts.get(row["file"], {}).get("sha256") == row["sha256"]
                  for row in result["file_manifest"])
    result["scoped_semantic_reviews_current"] = current
    result["semantic_receipts_not_current"] = len(receipts) - current
    result["without_current_scoped_review"] = result["files"] - current
    (arguments.out / "inventory.json").write_text(json.dumps(result, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(json.dumps({key: value for key, value in result.items() if key != "file_manifest"}, ensure_ascii=False))

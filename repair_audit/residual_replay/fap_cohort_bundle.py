"""Structural audit of a preregistered FAP cohort and a separately pinned replay receipt.

A pass is conditional statistical evidence, never certification of the labels,
exchangeability, source authentication or a numerical individual/survey FAP.
"""
import argparse
import csv
import hashlib
import io
import json
import math
import re
from pathlib import Path

from heldout_fap_gate import assess
from null_population import tic_number

SCHEMA = "tess-fap-cohort-v1"
SIDES = ("calibration", "validation")
ENDPOINTS = ("max_uncensored_sde", "max_signal_residue")
LABEL = "NO_KNOWN_TRANSIT_OR_ECLIPSE_AFTER_INDEPENDENT_REVIEW"
PRODUCT = re.compile(r"tess[0-9]{13}-s([0-9]{4})-([0-9]{16})-[0-9]{4}-s_lc\.fits")
SHA = re.compile(r"[a-f0-9]{64}")
TRACE_STATUS = {"SIGNIFICANT_TRANSIT", "SINGLE_EVENT_ONLY", "NO_SIGNIFICANT_TRANSIT"}
FIELD_PINS = ("engine_sha256", "harness_sha256", "runner_sha256")

def sha(raw):
    return hashlib.sha256(raw).hexdigest()

def pinned_json(raw, digest):
    if not SHA.fullmatch(digest) or sha(raw) != digest:
        raise ValueError("Bundle digest mismatch")
    def unique(items):
        result = {}
        for key, value in items:
            if key in result:
                raise ValueError("Duplicate JSON key")
            result[key] = value
        return result
    def invalid_constant(value):
        raise ValueError(f"Non-standard JSON constant: {value}")
    return json.loads(raw, object_pairs_hook=unique, parse_constant=invalid_constant)

def product_roster(plan, excluded):
    if plan.get("schema") != SCHEMA or plan.get("endpoint") not in ENDPOINTS:
        raise ValueError("Unsupported frozen cohort/endpoint")
    if any(not SHA.fullmatch(plan.get(key, "")) for key in FIELD_PINS):
        raise ValueError("Missing pipeline pin")
    for field in ("preregistration_reference", "population_reference",
                  "dependence_reference", "review_protocol_reference"):
        if not isinstance(plan.get(field), str) or not plan[field].strip():
            raise ValueError(f"Missing evidence reference: {field}")
    roster, names, targets, blocks = {}, set(), set(), set()
    review_records = set()
    for item in plan["targets"]:
        tic, split = item["tic_id"], item["split"]
        if type(tic) is not int or tic <= 0 or tic in excluded or tic in targets or split not in SIDES:
            raise ValueError("Excluded, overlapping, or invalid target")
        block = item["independent_block"]
        block = block.strip().casefold() if isinstance(block,str) else ""
        if not block or block in blocks:
            raise ValueError("Shared or missing dependence block")
        blocks.add(block)
        targets.add(tic)
        reference = item.get("review_reference")
        if item.get("review_status") != LABEL or not isinstance(reference,str) or not reference.strip():
            raise ValueError("Independently reviewed label required")
        review_pin = item.get("review_record_sha256", "")
        if not isinstance(review_pin,str) or not SHA.fullmatch(review_pin) or review_pin in review_records:
            raise ValueError("Distinct independent review record pin required per TIC")
        review_records.add(review_pin)
        if not item["products"]:
            raise ValueError("Missing target products")
        roster[tic] = (split, [])
        sectors = set()
        for row in item["products"]:
            name = row["file"]
            match = PRODUCT.fullmatch(name)
            if (not match or int(match[2]) != tic or int(match[1]) <= 0 or
                int(match[1]) in sectors or name in names or not SHA.fullmatch(row["sha256"])):
                raise ValueError("Invalid, duplicated, or mismatched SPOC product")
            sectors.add(int(match[1]))
            names.add(name)
            roster[tic][1].append((name,row["sha256"]))
    if {split for split, _ in roster.values()} != set(SIDES):
        raise ValueError("Both nonempty target splits are required")
    return roster, names

def trace_maxima(raw, expected):
    by_product = {}
    for name, trial, status, sde, residue, flag in csv.reader(io.StringIO(raw.decode("ascii")), delimiter="\t"):
        if status not in TRACE_STATUS or flag != ("true" if status=="SIGNIFICANT_TRANSIT" else "false"):
            raise ValueError("Invalid or incomplete trace step")
        scores = tuple(map(float,(sde,residue)))
        if any(not math.isfinite(x) or x < 0 for x in scores):
            raise ValueError("Invalid uncensored trace score")
        by_product.setdefault(name,[]).append((int(trial),flag,scores))
    if set(by_product) != expected:
        raise ValueError("Missing or unexpected replay product")
    for rows in by_product.values():
        rows.sort()
        if (len(rows)>3 or [i for i,_,_ in rows] != list(range(1,len(rows)+1))
            or any(flag != "true" for _,flag,_ in rows[:-1])):
            raise ValueError("Invalid adaptive pass sequence")
    return by_product

def audit(plan_raw, plan_digest, receipt_raw, receipt_digest, trace_raw, excluded,
          data_dir, review_dir):
    plan = pinned_json(plan_raw,plan_digest)
    roster,names = product_roster(plan,excluded)
    receipt = pinned_json(receipt_raw,receipt_digest)
    if (receipt.get("schema") != SCHEMA or receipt.get("plan_sha256") != plan_digest or
        receipt.get("trace_sha256") != sha(trace_raw) or receipt.get("completed") is not True or
        any(receipt.get(k) != plan[k] for k in FIELD_PINS)):
        raise ValueError("Receipt does not bind complete frozen run and trace")
    for item in plan["targets"]:
        if sha((review_dir/f"{item['tic_id']}.json").read_bytes()) != item["review_record_sha256"]:
            raise ValueError("Independent review file does not match frozen digest")
    expected = {name:digest for _, products in roster.values() for name,digest in products}
    for name,digest in expected.items():
        checksum = hashlib.sha256()
        with (data_dir/name).open("rb") as stream:
            for chunk in iter(lambda:stream.read(1024*1024),b""):
                checksum.update(chunk)
        if checksum.hexdigest() != digest:
            raise ValueError("FITS bytes do not match frozen digest")
    rows = trace_maxima(trace_raw,names)
    if (type(receipt.get("executed_products")) is not int or type(receipt.get("executed_passes")) is not int
        or receipt["executed_products"] != len(names) or receipt["executed_passes"] != sum(map(len,rows.values()))):
        raise ValueError("Trace coverage differs from pinned receipt")
    index = ENDPOINTS.index(plan["endpoint"])
    groups = {role:{} for role in SIDES}
    for tic,(side,products) in roster.items():
        groups[side][tic] = max(score[index] for name,_ in products for _,_,score in rows[name])
    result = assess(groups[SIDES[0]],groups[SIDES[1]],fixed_endpoint=plan["endpoint"])
    phase = plan.get("strict_fap_phase")
    if phase is not None:
        from strict_fap_stages import STAGES, assess_strict
        if not isinstance(phase, str) or phase not in STAGES:
            raise ValueError("Unknown frozen strict FAP phase")
        if phase == "0p1pct" and not SHA.fullmatch(str(plan.get("prior_strict_phase_receipt_sha256", ""))):
            raise ValueError("Freeze the independently checked 1% phase receipt before 0.1%")
        result["strict_stage"] = assess_strict(groups[SIDES[0]], groups[SIDES[1]], stage=phase)

    return dict(plan_sha256=plan_digest, receipt_sha256=receipt_digest,
                products=len(names), executed_passes=receipt["executed_passes"],
                externally_assumed_evidence=(
                    "Review authenticity, preregistration timestamp, trace authenticity, "
                    "within-split conditional independence and deployment exchangeability "
                    "require external evidence; matching hashes cannot establish them."),
                **result)

def prior_tics(*, include_method_pilot=True):
    base = Path(__file__).parent
    records = [json.loads(line) for path in (base.parent/"rc123_observed/results.jsonl",
               base.parent/"rc123_observed/holdout/observed.jsonl")
               for line in path.read_text().splitlines() if line]
    records += json.loads((base/"heldout_observed_products.json").read_text())
    records += [dict(tic_id=tic) for tic in
                json.loads((base/"control_candidates.json").read_text())["tic_ids"]]
    if include_method_pilot:
        records += json.loads((base/"pilot_2026_12_19_roster.json").read_text())["observations"]
    return {tic_number(r["tic_id"]) for r in records}

if __name__ == "__main__":
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument("plan",type=Path)
    cli.add_argument("plan_sha256")
    cli.add_argument("receipt",type=Path)
    cli.add_argument("receipt_sha256")
    cli.add_argument("trace",type=Path)
    cli.add_argument("fits_dir",type=Path)
    cli.add_argument("review_dir",type=Path)
    args=cli.parse_args()
    print(json.dumps(audit(args.plan.read_bytes(),args.plan_sha256,
                           args.receipt.read_bytes(),args.receipt_sha256,args.trace.read_bytes(),
                           prior_tics(),args.fits_dir,args.review_dir),indent=2,allow_nan=False))

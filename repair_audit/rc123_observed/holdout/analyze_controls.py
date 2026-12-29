"""Paired inverted-flux diagnostic; not a calibrated noise-only FAP."""
import json
import math
from collections import Counter
from pathlib import Path

def read(path):
    rows = [line.split() for line in Path(path).read_text().splitlines() if line.strip()]
    if len(rows) != len({r[0] for r in rows}):
        raise ValueError("Duplicate products: " + path)
    return {r[0]: r[1:] for r in rows}

def wilson(k, n):
    z = 1.959963984540054
    p = k / n
    center = (p + z*z/(2*n))/(1+z*z/n)
    half = z*math.sqrt(p*(1-p)/n+z*z/(4*n*n))/(1+z*z/n)
    return [max(0,center-half), min(1,center+half)]

def classify(row):
    if row == ["INVALID"]:
        return None
    if len(row) != 8:
        raise ValueError("Unexpected output columns")
    if row[6] not in ("SIGNIFICANT_TRANSIT", "NO_SIGNIFICANT_TRANSIT", "SINGLE_EVENT_ONLY"):
        return None
    if not math.isfinite(float(row[5])):
        return None
    return row[6] == "SIGNIFICANT_TRANSIT"

def self_test():
    for status, expected in [("SIGNIFICANT_TRANSIT", True), ("NO_SIGNIFICANT_TRANSIT", False), ("SINGLE_EVENT_ONLY", False), ("INVALID_CADENCES", None)]:
        row = ["1", "2", "120", "100", "0", "0", status, "1"]
        assert classify(row) is expected, status
    assert classify(["INVALID"]) is None
    assert classify(["1","2","120","100","0","nan","SIGNIFICANT_TRANSIT","2"]) is None
    assert 0 <= wilson(0,60)[0] <= wilson(0,60)[1] < 1
    assert 0 < wilson(60,60)[0] <= wilson(60,60)[1] <= 1

def main():
    self_test()
    records = [json.loads(x) for x in Path("observed.jsonl").read_text().splitlines()]
    names = {r["file"] for r in records}
    if len(records) != 120 or len(names) != 120 or len({r["tic_id"] for r in records}) != 120:
        raise ValueError("Unexpected frozen manifest")
    original, control = read("kotlin.txt"), read("sign-control.txt")
    if set(original) != names or set(control) != names:
        raise ValueError("Manifest mismatch")
    for fp in (False, True):
        group = [r for r in records if ("toi" in r) == fp]
        pairs = []
        excluded = Counter()
        for r in group:
            a, b = original[r["file"]], control[r["file"]]
            x, y = classify(a), classify(b)
            if x is None or y is None:
                def status(row):
                    return row[6] if len(row) == 8 else 'INVALID_PRODUCT'
                excluded[(status(a),status(b))] += 1
                print(json.dumps(dict(excluded_product=r['file'], original=a, control=b)))
            if x is not None and y is not None:
                if a[:4] != b[:4]:
                    raise ValueError("Observation identity or row count changed")
                pairs.append((x,y))
        n = len(group)
        k = sum(y for x,y in pairs)
        missing = n-len(pairs)
        print(json.dumps(dict(group="catalog_FP" if fp else "confirmed_hosts",
            selected=n, valid_pairs=len(pairs), missing=missing,
            excluded_status_pairs=[dict(original=a,control=b,count=c) for (a,b),c in sorted(excluded.items())],
            both=sum(x and y for x,y in pairs),
            original_only=sum(x and not y for x,y in pairs),
            control_only=sum(not x and y for x,y in pairs),
            neither=sum(not x and not y for x,y in pairs),
            control_rate_bounds=[k/n,(k+missing)/n],
            descriptive_wilson_valid_pairs=wilson(k,len(pairs)) if pairs else None,
            calibrated_fap=False)))

if __name__ == "__main__":
    main()

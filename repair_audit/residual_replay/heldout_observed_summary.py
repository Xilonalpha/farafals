"""Recompute descriptive diagnostics on the six SHA-pinned TESS observations."""
import csv
import hashlib
import json
import math
import sys
from pathlib import Path

from heldout_fap_gate import assess
from null_diagnostics import diagnostics
from summarize_fap_trace import summarize

def audit(root, manifest):
    trace = summarize(root/"faptrace.tsv")
    by_name = {r["product"]:r for r in trace["observations"]}
    expected = {r["file"] for r in manifest}
    if set(by_name) != expected or len(expected) != len(manifest):
        raise ValueError("Missing or repeated exploratory product")
    output = []
    for r in manifest:
        name = r["file"]
        if Path(name).name != name or f"-s{r['sector']:04d}-{r['tic_id']:016d}-" not in name:
            raise ValueError("Product identity mismatch")
        if hashlib.sha256((root/name).read_bytes()).hexdigest() != r["sha256"]:
            raise ValueError("FITS SHA mismatch")
        with (root/(name+".residual.csv")).open() as f:
            residuals = list(csv.DictReader(f))
        noise = diagnostics([float(e["btjd"]) for e in residuals],
                            [float(e["residual"]) for e in residuals])
        with (root/(name+".peaks.tsv")).open() as f:
            peaks = list(csv.DictReader(f, delimiter="\t"))
        observation = by_name[name]
        if (len(peaks) != observation["trials"] or
            [int(p["pass"]) for p in peaks] != list(range(1,len(peaks)+1)) or
            [p["status"] for p in peaks] != observation["statuses"] or
            any(int(p["groupedCadences"]) != len(residuals) for p in peaks)):
            raise ValueError("Inconsistent trace and peak statistics")
        a = float(peaks[0]["periodogramLeadDays"])
        aliases = []
        for p in peaks[1:]:
            b = float(p["periodogramLeadDays"])
            span = float(p["firstPassBaselineDays"])
            if not all(math.isfinite(x) and x > 0 for x in (a,b,span)):
                raise ValueError("Invalid period or baseline")
            ratio = max(a,b)/min(a,b)
            aliases.append(dict(pass_number=int(p["pass"]),lead_days=b,
                retained=p["retainedByResidualFilter"]=="true",ratio=ratio,
                drift_cycles=span*abs(1/min(a,b)-round(ratio)/max(a,b))))
        output.append(dict(file=name, tic_id=r["tic_id"], population=r["status"],
                           accepted=int(peaks[0]["parsedCadences"]),
                           first_lead_days=a, first_status=observation["statuses"][0],
                           max_uncensored_sde=observation["max_sde"],
                           noise=noise, alias_diagnostics=aliases))
    # No positive control or unreviewed object can serve as an independently
    # established null. Report absence of evidence, not 0 events in 6 nulls.
    return dict(observed_products=len(output), search_passes=trace["trials"],
                products=output, fap_gate=assess({}, {}, fixed_endpoint="max_uncensored_sde"))

if __name__ == "__main__":
    manifest = json.loads((Path(__file__).parent/"heldout_observed_products.json").read_text())
    print(json.dumps(audit(Path(sys.argv[1]),manifest),indent=2,allow_nan=False))

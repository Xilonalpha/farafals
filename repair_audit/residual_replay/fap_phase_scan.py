"""Exploratory off-ephemeris scans of existing Kotlin TESS replay products; no FAP."""
import argparse
import ast
import json
from pathlib import Path
import unittest

import numpy as np
from fap_invariance import broaden, contrasts, grid, sha, write
from fap_multisector import PLAN
from fap_noise_models import STEP

OFFSETS = tuple(i / 16 for i in range(1, 16))
MIN_EVENTS = 2

def read_grid(tsv, tic, sector):
    header, *lines = tsv.read_text().splitlines()
    if header.split("\t") != ["PARSED", str(tic), str(sector), str(len(lines))]:
        raise ValueError(f"Kotlin TSV provenance mismatch: {tsv.name}")
    vals = np.array([[float(z) for z in line.split("\t")] for line in lines])
    if vals.ndim != 2 or vals.shape[1] != 3 or not (np.diff(vals[:, 0]) > 0).all():
        raise ValueError(f"Malformed Kotlin TSV: {tsv.name}")
    return grid(vals)

def overlaps_guard(start, end, spec):
    # Contrast support includes ingress box AND both baseline arms. Extend each
    # edge by half a grid bin to cover the binned contributing timestamp extent.
    start -= STEP / 2
    end += STEP / 2
    e, p = spec["epoch"], spec["period"]
    base, slope = spec["hours"] / 48 + 3 * spec.get("epoch_sigma", 0), 3 * spec.get("p_sigma", 0)
    if not (p > slope >= 0 and base > 0):
        raise ValueError("Invalid ephemeris guard")
    # Each edge is increasing on either side of cycle 0. A sufficient finite
    # superset comes from |j| <= (max(|start-e|,|end-e|)+base)/(p-slope).
    # Invert both guards on each half-axis for a tight set of candidate cycles.
    import math
    for positive in (False, True):
        m = slope if positive else -slope
        lo = math.floor((start-e-base)/(p+m))
        hi = math.ceil((end-e+base)/(p-m))
        if hi - lo > 10000:
            raise ValueError("Ephemeris guard too wide to enumerate safely")
        for j in range(max(0,lo) if positive else lo, (hi if positive else min(hi,0))+1):
            center = e+j*p
            half = spec["hours"]/48 + broaden(spec,j)
            if start <= center+half and center-half <= end:
                return True
    return False

def scan(obs, spec, offset, reference, known_positive):
    phase = dict(spec, epoch=spec["epoch"] + spec["period"] * offset)
    try:
        _, _, y, H, starts, ends, cycles = contrasts([obs],phase)
    except ValueError as exc:
        prefix = "unusable or overlapping events: "
        if not str(exc).startswith(prefix):
            raise
        n = len(ast.literal_eval(str(exc)[len(prefix):]))
        if n >= MIN_EVENTS:
            raise
        return dict(offset_cycles=offset, coverage_valid_events=n, guard_excluded_cycles=None,
                    retained_events=None, mean_depth_ppm=None, status="INSUFFICIENT_BEFORE_GUARD")
    flags = [known_positive and overlaps_guard(a,b,spec) for a,b in zip(starts,ends)]
    valid = [i for i,f in enumerate(flags) if not f]
    dppm = ((H@y)*(1e6/reference))[valid]
    retained = len(valid)
    return dict(offset_cycles=offset, coverage_valid_events=len(cycles),
                guard_excluded_cycles=[j for j,f in zip(cycles,flags) if f],
                retained_events=retained, mean_depth_ppm=float(dppm.mean()) if retained>=MIN_EVENTS else None,
                retained_cycles=[cycles[i] for i in valid],
                depths_ppm=dppm.tolist(),
                status="EXPLORATORY" if retained>=MIN_EVENTS else "INSUFFICIENT_AFTER_GUARD")

def main(argv=None):
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument("replay",type=Path)
    cli.add_argument("out",type=Path)
    args=cli.parse_args(argv)
    args.out.mkdir(parents=True,exist_ok=True)
    spec_path=args.out/"phase-scan-preregistered.json"
    write(spec_path,dict(offset_cycles=OFFSETS,min_events=MIN_EVENTS,
                  transit_guard="Exclude whole contrast support (baseline + half-grid-bin included) intersecting known WASP-126 b nominal duration + existing 3-sigma upper ephemeris envelope; not an absolute duration bound",
                  same_target_reused=True, independent_controls=False, certified_FAP="UNAVAILABLE"))
    summary_path=args.replay/"multisector-summary.json"
    existing=json.loads(summary_path.read_text())
    if existing["no_FAP_activated"] is not True:
        raise ValueError("Unexpected replay mode")
    manifest={}
    replay_sha=sha(args.replay/"preregistered-multisector.json")
    if existing["preregistration_sha256"] != replay_sha:
        raise ValueError("Replay preregistration digest mismatch")
    for label,plan in PLAN.items():
        lock_path=args.replay/f"{label}-multisector-freeze.json"
        lock=json.loads(lock_path.read_text())
        spec=lock["ephemeris"]
        if (lock["preregistration_sha256"] != replay_sha
                or any(spec.get(k)!=val for k,val in plan.items())
                or not np.isfinite(lock["reference_flux"]) or not lock["reference_flux"]>0):
            raise ValueError("Phase-scan inputs violate frozen replay plan")
        positive=label=="known_positive"
        nominal={r["sector"]:r["sector_mean_depth_ppm"] for r in existing["experiment"][label]["rows"]}
        products=[]
        for sector in plan["heldout"]:
            path=args.replay/f"MULTI-HOLDOUT-{plan['tic']}-{sector}.tsv"
            obs=read_grid(path,plan["tic"],sector)
            phases=[scan(obs,spec,q,lock["reference_flux"],positive) for q in OFFSETS]
            products.append(dict(sector=sector, kotlin_tsv_sha256=sha(path), phases=phases,
                                 nominal_depth_ppm=nominal.get(sector)))
        columns=[]
        for i,q in enumerate(OFFSETS):
            paired=[(r["nominal_depth_ppm"],r["phases"][i]["mean_depth_ppm"]) for r in products
                    if r["nominal_depth_ppm"] is not None and r["phases"][i]["mean_depth_ppm"] is not None]
            columns.append(dict(offset_cycles=q,matched_sectors=len(paired),
                         mean_nominal_minus_shifted_ppm=float(np.mean([a-b for a,b in paired])) if paired else None))
        print(label,"sector_count",len(products),"paired_sectors_by_phase",
              [row["matched_sectors"] for row in columns],flush=True)
        paired_means=[r['mean_nominal_minus_shifted_ppm'] for r in columns if r['matched_sectors']]
        if paired_means:
            print('DIAGNOSTIC',label,'offsets_with_pairs',len(paired_means),'min_max_nominal_minus_shifted_ppm',min(paired_means),max(paired_means),flush=True)
        manifest[label]=dict(rows=products,same_sector_nominal_minus_shifted=columns,
                            frozen_lock_sha256=sha(lock_path), declared_null_membership="NOT_ESTABLISHED")
    write(args.out/"phase-scan-summary.json",dict(experiment=manifest,replay_summary_sha256=sha(summary_path),
           preregistration_sha256=sha(spec_path),certified_FAP="UNAVAILABLE",
           dependence="All offsets reuse the same target and frequently the same cadences; no independent null counts or phase ranks."))

class GuardTests(unittest.TestCase):
    def test_straddle_negative_positive_and_distant_cycles(self):
        for j in (-1000,-10,0,10,1000):
            t=500+j*3.
            spec=dict(epoch=500.,period=3.,hours=3.,p_sigma=2e-6,epoch_sigma=1e-4)
            self.assertTrue(overlaps_guard(t-.07,t-.06,spec))
            self.assertFalse(overlaps_guard(t+.4,t+.5,spec))
            self.assertTrue(overlaps_guard(t+.06,t+.1,spec))
    def test_bin_edge_and_exact_touch(self):
        spec=dict(epoch=0.,period=3.,hours=3.)
        edge=spec["hours"]/48+STEP/2
        self.assertTrue(overlaps_guard(edge,edge,spec))
        self.assertFalse(overlaps_guard(edge+1e-6,edge+1e-5,spec))
    def test_against_direct_cycle_enumeration(self):
        rng=np.random.default_rng(126)
        spec=dict(epoch=500.,period=3.2,hours=3.,p_sigma=.0002,epoch_sigma=1e-4)
        for t in rng.uniform(-1000,2000,300):
            expected=any(t-STEP/2<=500+3.2*j+3/48+broaden(spec,j) and
                         500+3.2*j-3/48-broaden(spec,j)<=t+.02+STEP/2 for j in range(-500,501))
            self.assertEqual(overlaps_guard(t,t+.02,spec),expected)

if __name__=="__main__":
    main()

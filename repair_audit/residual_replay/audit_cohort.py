"""Audit an unreviewed archive from fap-control-acquisition. No null labels inferred."""
import csv
import hashlib
import json
import math
import sys
from pathlib import Path
from null_population import tic_number
from null_diagnostics import diagnostics
from summarize_fap_trace import summarize


def audit(root):
    here = Path(__file__).resolve().parent
    known = {int(row[1]) for row in csv.reader((here/'replay.tsv').read_text().splitlines(), delimiter='\t')}
    for name in ('results.jsonl', 'holdout/observed.jsonl'):
        known.update(tic_number(json.loads(line)['tic_id']) for line in
                     (here.parent/'rc123_observed'/name).read_text().splitlines() if line)
    manifest = json.loads((root/'controls.json').read_text())
    entries = [r for r in manifest if r['status']=='UNREVIEWED_CANDIDATE']
    trace = summarize(root/'faptrace.tsv')
    if trace != json.loads((root/'fap-summary.json').read_text()):
        raise ValueError('Trace summary mismatch')
    names = {r['file'] for r in entries}
    tics = {int(r['tic_id']) for r in entries}
    if (len(names)!=len(entries) or len(tics)!=len(entries) or
        names!={r['product'] for r in trace['observations']} or
        trace['complete_products']!=len(entries)):
        raise ValueError('Duplicate TIC or inconsistent product coverage')
    stats = []
    for r in entries:
        name = r['file']
        if (Path(name).name != name or f"-s{int(r['sector']):04d}-{int(r['tic_id']):016d}-" not in name
            or hashlib.sha256((root/name).read_bytes()).hexdigest()!=r['sha256']):
            raise ValueError(name)
        with (root/(name+'.residual.csv')).open() as f:
            data = list(csv.DictReader(f))
        d = diagnostics([float(x['btjd']) for x in data],[float(x['residual']) for x in data])
        old = json.loads((root/(name+'.residual.csv.diagnostics.json')).read_text())
        for key in ('cadences','segments','robust_sigma','tail_fraction_3sigma','median_cadence_days'):
            if not math.isclose(d[key],old[key],rel_tol=1e-10):
                raise ValueError((name,key))
        for a,b in zip(d['lag_diagnostics'],old['lag_diagnostics'],strict=True):
            if a['pairs']!=b['pairs'] or (a['correlation']!=b['correlation'] and
                not math.isclose(a['correlation'],b['correlation'],abs_tol=1e-10)):
                raise ValueError((name,a))
        stats.append(d)
    def bounds(values):
        xs = [x for x in values if x is not None]
        return [min(xs),max(xs)] if xs else None
    return dict(unreviewed=len(entries),prior_tic_overlap=sorted(tics & known),
        passes=trace['trials'],additional_passes=trace['trials']-len(entries),
        significant_primary=sum(x['statuses'][0]=='SIGNIFICANT_TRANSIT' for x in trace['observations']),
        cadence_rows=sum(x['cadences'] for x in stats),
        segments=bounds(x['segments'] for x in stats),
        lag1=bounds(x['lag_diagnostics'][0]['correlation'] for x in stats),
        tail_fraction_3sigma=bounds(x['tail_fraction_3sigma'] for x in stats),
        individual_fap='UNAVAILABLE',survey_fap='UNAVAILABLE')


if __name__=='__main__':
    print(json.dumps(audit(Path(sys.argv[1])),indent=2,allow_nan=False))

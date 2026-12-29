#!/usr/bin/env python3
"""Compare frozen TIC 53847727 quarter alias with two documented EB periods.
Run after replay-quarter-alias.py. This comparison is descriptive, not a gate.
"""
import csv
from pathlib import Path
import runpy
import statistics
import sys

HERE = Path(__file__).resolve().parent
reference = runpy.run_path(str(HERE / 'replay-coherent-matched.py'))
TIC = '53847727'
# https://www.mdpi.com/2624-8174/8/4/81, Table 5. The latter fit uses
# sectors 17/57/84 and thus is not an observationally independent validation.
MODELS = {'TESS_EB_S17': (3.01125863, 1765.704907),
          'PUBLISHED_S17_S57_S84': (3.01104795, 1765.704989)}

def rows(name):
    with (HERE / name).open() as source:
        return [r for r in csv.DictReader(source, delimiter='\t') if r['tic'] == TIC]

frozen, = [r for r in rows('reference-tls-wotan-results.tsv')
           if (r['method'], r['discovery_arm'], r['phase_shift'])
           == ('KOTLIN_COHERENT', 'RAW_PDCSAP', '0.0')]
step, epoch = [float(frozen[k]) for k in ('period_d', 'epoch_BTJD')]
period = 4 * step
print('sector model period_difference_seconds phase1_primary_offset_minutes phase3_halfphase_offset_minutes')
for product in rows('kotlin-coherent-control-products.tsv'):
    time, *_ = reference['read_lc'](Path(sys.argv[1]), product)
    midpoint = statistics.median(time)
    for model,(published_period, published_epoch) in MODELS.items():
        def offset(phase_class, reference_phase):
            base = epoch + phase_class * step
            event = base + period * round((midpoint - base) / period)
            delta = event - published_epoch - reference_phase * published_period
            return (delta - published_period * round(delta / published_period)) * 1440
        print(product['sector'], model, *(f'{x:.3f}' for x in
              ((period - published_period) * 86400, offset(1, 0), offset(3, .5))))

"""Finite case diagnostic for the previously reported 1/4-period grazing EB alias."""
from pathlib import Path
import runpy
import csv
import sys
import math

here = Path(__file__).resolve().parent
ref = runpy.run_path(str(here / 'replay-coherent-matched.py'))
def rows(file):
    with (here / file).open() as stream:
        return [r for r in csv.DictReader(stream, delimiter='\t') if r['tic'] == '53847727']
products = rows('kotlin-coherent-control-products.tsv')
if [int(r['sector']) for r in products] != [17,57,84]:
    raise ValueError('Wrong panel')
fits = [r for r in rows('reference-tls-wotan-results.tsv') if r['phase_shift'] == '0.0' and
        (r['method'], r['discovery_arm']) in [('BLS','RAW'),('KOTLIN_COHERENT','RAW_PDCSAP')]]
if len(fits) != 2:
    raise ValueError('Expected two frozen discovery predictions')
print('sector arm phase_shift class expected covered bracketed depth_ppm formal_score_not_sigma')
for product in products:
    data = ref['read_lc'](Path(sys.argv[1]),product)
    for fit in fits:
        p,t,d = [float(fit[k]) for k in ('period_d','epoch_BTJD','duration_d')]
        if 2.5*d >= .49*p:
            raise ValueError('Partition would change window width')
        for shift in (0.,.5):
            def evaluate(multiplier,index):
                values = ref['matched'](data,multiplier*p,t+(shift+index)*p,d,120/86400)
                print(product['sector'],fit['method'],shift,'all' if multiplier == 1 else index,
                      *[v if v is not None else 'NA' for v in values[:5]])
                return values
            combined = evaluate(1,0)
            parts = [evaluate(4,i) for i in range(4)]
            if any(sum(row[j] for row in parts) != combined[j] for j in range(3)):
                raise ValueError('Lost windows during partition')
            if product['sector']=='84' and shift == 0:
                if not math.isclose(combined[3],float(fit['signed_depth_ppm']),abs_tol=.001):
                    raise ValueError('Original held-out result changed')

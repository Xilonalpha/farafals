from pathlib import Path
import csv,sys
def tsv(p): return [r.split('\t') for r in Path(p).read_text().splitlines()]
fit={v[1]:v for v in tsv('tls.log') if v[0]=='RECEIPT'}
old={v[0]:v for v in tsv('nominees.tsv') if v[1]=='2'}
test={v[0]:v for v in tsv('tls-heldout.tsv') if v[1]=='2'}
assert fit.keys()==old.keys()==test.keys()
print('tic\tname\tcatalog_period\tKotlin_period\tTLS_period\tTLS_relative_period_error\tTLS_grid\tTLS_B_status\tTLS_B_supported\tTLS_B_covered\tTLS_B_controls\tTLS_B_repeat\tTLS_A_morphology\tTLS_B_morphology\tTLS_third_alias')
with open(sys.argv[1]) as f:
 for r in csv.DictReader(f,delimiter='\t'):
    if r['source']!='KOI_CUMULATIVE': continue
    tic=r['tic']; p=float(r['period']); a=fit[tic]; b=test[tic]
    print('\t'.join([tic,r['name'],str(p),old[tic][8],a[3],str(abs(float(a[3])-p)/p),a[8],b[6],b[8],b[7],b[9],b[10],b[17],b[13],b[14]]))

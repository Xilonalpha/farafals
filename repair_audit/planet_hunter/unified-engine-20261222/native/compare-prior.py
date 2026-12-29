"""Reconcile against existing native upstream outputs, not an independent trial."""
import csv, pathlib, sys
root=pathlib.Path(__file__).resolve().parents[2]
old={}
for f in ('fresh.txt','fourth.txt'):
    for line in (root/'astropy-native'/f).read_text().splitlines():
        r=line.split('\t');old[(r[0],float(r[1]))]=r
fields=['period','epoch','depth','error','durationDays','likelihood','snr']
rows=list(csv.DictReader(open(pathlib.Path(__file__).with_name('replay.tsv')),delimiter='\t'))
d={n:0 for n in fields}
for r in rows:
    o=old[(r['tic'],float(r['period']))]
    for i,n in enumerate(fields,1):d[n]=max(d[n],abs(float(r[n])-float(o[i])))
    assert [r[k] for k in ['A_max','B_status','B_covered','B_supported','B_controls']]==o[8:13]
assert len(rows)==48 and all(v<=3e-17 for v in d.values())
print('comparisons',len(rows),'max differences',d)
for tic in sorted({r['tic'] for r in rows}):
    g=[r for r in rows if r['tic']==tic]
    b=next(r for r in g if r['A_max']=='true')
    alt=[r for r in g if r['A_max']=='false' and r['B_status']=='REPEATED']
    print(tic, b['B_status'],b['A_morphology'],b['B_morphology'],
          [(x['period'],x['A_morphology'],x['B_morphology']) for x in alt])

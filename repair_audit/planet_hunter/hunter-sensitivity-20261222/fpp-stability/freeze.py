import csv,pathlib
root=pathlib.Path('/workspace/scratch/a1e1e1b875ba/repo/repair_audit/planet_hunter/independent-astropy-grid-20261222/fresh')
selected={'103633434','21744120','153742549','366517337'}
rows={r['tic']:r for r in csv.DictReader(open(root/'manifest.tsv'),delimiter='\t') if r['tic'] in selected}
nom={r['tic']:r for r in csv.DictReader(open(root/'nominees.tsv'),delimiter='\t') if r['tic'] in selected and r['method']=='KOTLIN'}
assert rows.keys()==nom.keys()==selected
with open('frozen.tsv','w') as f:
 w=csv.writer(f,delimiter='\t',lineterminator='\n');w.writerow(['tic','sectorA','fileA','shaA','fileTPF','period','epoch','duration_days','depth','name','class']);
 for x,r in rows.items():w.writerow([x,r['sectorA'],r['fileA'],r['shaA'],r['fileA'].replace('_lc.fits','_tp.fits'),*[nom[x][k] for k in ('period','epoch','duration_days','depth')],r['name'],r['class']])

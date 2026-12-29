import csv,pathlib,statistics
root=pathlib.Path("repo/repair_audit/planet_hunter")
files=[root/"individual-noise-20261222/old-conditional.tsv",root/"third-paired/run-conditional.tsv",root/"third-paired/holdout/run-conditional.tsv"]
names={'178284729','229751802','233120979'}
with open('geometry-sensitivity.tsv','w') as f:
 w=csv.writer(f,delimiter='\t');w.writerow(['tic','shape_count','fit_depth_min_ppm','fit_depth_max_ppm','conditional_error_min_ppm','conditional_error_max_ppm','shape_span_div_max_conditional_error','source'])
 for p in files:
  rows=list(csv.DictReader(p.open(),delimiter='\t'))
  for tic in names:
   r=[r for r in rows if r['tic']==tic and r['band']=='STANDARD' and r['searchTrend']=='ORIGINAL' and r['BdepthPpm']!='null' and r['BdepthErrorPpm']!='null']
   if not r:continue
   depth=[float(x['BdepthPpm']) for x in r];err=[float(x['BdepthErrorPpm']) for x in r]
   w.writerow([tic,len(r),min(depth),max(depth),min(err),max(err),(max(depth)-min(depth))/max(err),str(p.relative_to(root))])

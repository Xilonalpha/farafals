#!/usr/bin/env python3
"""Pinned third-party public metadata audit; no individual target values persisted or displayed."""
from pathlib import Path
import hashlib,subprocess,gzip,csv,io,json,collections,math,ast
from decimal import Decimal as D,getcontext
if not __debug__: raise RuntimeError('Assertions required')
HERE=Path(__file__).resolve().parent
PLAN='6d6d5bc746486a3e22fa2ba964d53004902690490242223293b0c10818000581'
HEAD='e2eee928fd621f75c1621f6b4206d34bb222ae59';TREE='96076f328771561a54a8c9d574d79aea5c0e8bf0'
H=lambda b:hashlib.sha256(b).hexdigest()
assert H((HERE/'EXTERNAL_SOURCE_PLAN.json').read_bytes())==PLAN
assert H((HERE/'head.json').read_bytes())=='2e6eb4ae8bd23a5fcbfb09e9655f8733c6f8233aad599cc34fed30a14ac0a6ee'
raw=(HERE/'tree.json').read_bytes();assert H(raw)=='776d0fa8246a8e25746109a6f6162baa066cf7871a7ed428e3394fc4865968ed'
tree=json.loads(raw);assert tree['sha']==TREE and not tree['truncated'];entries={x['path']:x for x in tree['tree']};assert len(entries)==8223
paths=list(entries)
source_names=['pipeline/search.py','pipeline/fa_classifier.py','pipeline/inverted_clean.py','pipeline/independent_sample.py','pipeline/build_allsky_targets.py','validation/false_alarm_classifier.md','validation/independent_boundary/README.md','validation/fpp_combination.md','README.md','LICENSE']
source_sha={}
for name in source_names:
 b=(HERE/'sources'/name).read_bytes();assert len(b)==entries[name]['size'] and hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()==entries[name]['sha'];source_sha[name]=H(b)
source=(HERE/'sources/pipeline/search.py').read_text();p=ast.parse(source);f=next(x for x in p.body if isinstance(x,ast.FunctionDef) and x.name=='prepare');lines=source.splitlines();body='\n'.join(lines[f.lineno-1:f.end_lineno]);assert body.index('ok &= r < 4 * sig')<body.index('if INVERT:')<body.index('r = -r')<body.index('e = rolling_std(t, r)')
# Public aggregate metadata only: do not store the downloaded CSV data or expose individual fields.
def fetch_table(name):
 e=entries[name];assert e['size']<=5000000
 url=f'https://raw.githubusercontent.com/eumemic/exoplanets/{HEAD}/{name}'
 result=subprocess.run(['curl','-f','-L','-sS','--connect-timeout','8','--max-time','60','--max-filesize','5000000',url],capture_output=True,check=True)
 b=result.stdout;assert len(b)==e['size'] and hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()==e['sha']
 bh=H(b);b=gzip.decompress(b)if name.endswith('.gz')else b
 reader=csv.reader(io.StringIO(b.decode('utf-8-sig')));header=next(reader);assert len(header)==len(set(header));keys={x:header.index(x)for x in ['label','inv_set','band','cls','score_h','pass','repeats','pixel_check']if x in header}
 groups=collections.Counter();retention=collections.Counter();passes=collections.Counter();count=0
 for row in reader:
  if not row:continue
  assert len(row)==len(header);count+=1
  if {'label','inv_set','band','cls'}<=keys.keys():
   # Whitelist only the schema's public non-identifying grouping values.
   label,sample,band,cls=(row[keys[k]]for k in ('label','inv_set','band','cls'))
   assert label in ('real','inv','inverted') and sample in ('','0','0.0','1','1.0','2','2.0') and band in ('low','hi','high')
   assert cls in ('clean','offset','neighbour','neighbor','missing','no_image','missing_image','close','close_nb','no_pixel','unresolved'),('unexpected class label; do not print individual records')
   group=(label,sample,band,cls);groups[group]+=1
   if 'score_h' in keys:
    x=row[keys['score_h']];passed='unavailable' if not x else 'pass' if float(x)>=.8 else 'fail';retention[(*group,passed)]+=1
  if 'pixel_check' in keys and {'inv_set','band'}<=keys.keys():
   sample,band,cls=(row[keys[k]]for k in ('inv_set','band','pixel_check'));assert sample in ('1','2') and band in ('low','hi') and cls in ('clean','offset','close_nb','no_pixel');groups[('inverted',sample,band,cls)]+=1
  if {'pass','repeats'}<=keys.keys():
   ps=row[keys['pass']];assert ps in ('first','QLP re-search');passes[(ps,bool(row[keys['repeats']]))]+=1
 return {'name':name,'git_blob_sha1':e['sha'],'raw_sha256':bh,'bytes':e['size'],'selected_signal_rows':count,'schema':header,'group_counts':[{'label':k[0],'inv_set':k[1],'band':k[2],'pixel_class':k[3],'rows':v}for k,v in sorted(groups.items())],'published_cut_retention':[{'label':k[0],'inv_set':k[1],'band':k[2],'pixel_class':k[3],'state':k[4],'rows':v}for k,v in sorted(retention.items())],'union_pass_repeat_counts':[{'pass':k[0],'repeated':k[1],'rows':v} for k,v in sorted(passes.items())]}

def cp_upper_small(k,n):
 # Exact binomial CDF via Decimal recurrence and bisection; one-sided 97.5%.
 getcontext().prec=60;lo=D(0);hi=D(1);alpha=D(1)/40
 for _ in range(160):
  p=(lo+hi)/2;q=1-p;v=q**n;s=v
  for j in range(k):v=v*(n-j)*p/((j+1)*q);s+=v
  if s>alpha:lo=p
  else:hi=p
 return float((lo+hi)/2)

names=['validation/false_alarms_inverted_798769_stars.csv','validation/false_alarm_classifier_table.csv.gz','validation/false_alarm_classifier_scores.csv.gz','validation/false_alarm_classifier_scores_star.csv.gz','validation/inverted_clean_low.csv']
# Independent external numerical illustrations are conditional on IID selected external events and fixed baseline; not a confidence bound on Hunter.
scale=4039203/798769;baseline=86*scale
out={'scope':'PINNED_EXTERNAL_PUBLIC_METADATA_AND_NONIDENTIFYING_AGGREGATES_NOT_HUNTER_FAP','plan_sha256':PLAN,'repository_commit':HEAD,'source_sha256':source_sha,'tree_entries':len(entries),'tree_not_truncated':True,
 'denominator_manifest_availability':{'data_catalog_blobs':sum(x.startswith('data/catalogs/') and entries[x]['type']=='blob' for x in paths),'results_cloud_blobs':sum(x.startswith('results_cloud/')and entries[x]['type']=='blob' for x in paths),'parquet_blobs':sum(x.endswith('.parquet')for x in paths),'sample_parquet_present':any(x.endswith('/sample.parquet')or x=='sample.parquet' for x in paths),'manifest_parquet_present':any(x.endswith('/manifest.parquet')or x=='manifest.parquet'for x in paths),'fits_blobs':sum(x.lower().endswith(('.fits','.fits.gz'))for x in paths)},
 'tables':[],'search_semantics':{'asymmetric_positive_clipping_before_inversion':True,'adaptive_prewhitening':True,'empirical_rolling_errors_after_inversion':True,'different_from_Hunter':True},
 'conditional_external_retention_illustrations':[{'k':k,'n':n,'observed':k/n,'one_sided_97_5pct_exact_binomial_upper_assuming_iid':cp_upper_small(k,n)}for k,n in [(0,35),(5,268),(1,32)]],
 'published_union_design_illustration':{'baseline_inverted_clean_signals':86,'scale_reported_targets':scale,'conditional_baseline_signal_count':baseline,'retention_k':1,'retention_n':32,'plugin_expected_false_signal_count':baseline/32,'conditional_upper_false_signal_count':baseline*cp_upper_small(1,32),'selected_real_signal_count':144,'conditional_upper_fraction_of_selected_real':baseline*cp_upper_small(1,32)/144},'certified_independent_Hunter_nulls':0,'fap':None,'fpp':None,'nfpp':None,'protected_access':False,'individual_data_retained':False}
for name in names:
 t=fetch_table(name);out['tables'].append(t);print(name,t['selected_signal_rows'],t['schema'],file=__import__('sys').stderr)
print(json.dumps(out,sort_keys=True,indent=2,allow_nan=False))

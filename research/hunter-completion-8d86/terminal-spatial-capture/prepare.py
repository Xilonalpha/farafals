"""Re-use authenticated, previously archived public regression cone rows; no new query."""
from pathlib import Path
import csv,hashlib,json,sys
root=Path(sys.argv[1])
pins={'FIELD_231717326_COUNT.body':'f4bd5427a8719a9b15983f02af317cbc27fea393894f83d511e1e70e05219f14','FIELD_231717326_ROWS.body':'18e982c8c0bb2c40dc3f2b721f333bc36f4e8989623b8b79baf87f28940ef5eb','FIELD_259377017_COUNT.body':'48acdc44d4fffe885e419f6382df0c63b222ddf9fd01ed5df40ddac129f57346','FIELD_259377017_ROWS.body':'4c82c49273c6856b13cde299ef73fde3fcdab75ed7065c24ed70fe3138285e40'}
for n,h in pins.items():assert hashlib.sha256((root/n).read_bytes()).hexdigest()==h,n
centers={'231717326':(80.4975363425475,-52.774747695607616),'259377017':(68.41609923470311,-51.957431176233946)}
case_counts={}
with open('ARCHIVED_CONES.tsv','w') as f:
 for tic,(ra,dec) in centers.items():
  for suffix in ['COUNT','ROWS']:assert (root/f'FIELD_{tic}_{suffix}.status').read_text().strip()=='200'
  count=int(next(csv.DictReader((root/f'FIELD_{tic}_COUNT.body').open()))['n'])
  rows=list(csv.DictReader((root/f'FIELD_{tic}_ROWS.body').open()))
  ids=[int(x['source_id']) for x in rows]
  assert len(rows)==len(set(ids))==count and ids==sorted(ids) and all(0<i<2**63 for i in ids)
  f.write(f'CENTER\t{tic}\t{ra}\t{dec}\t{count}\n')
  for row in rows:f.write('\t'.join(row[k] or 'UNKNOWN' for k in ['source_id','ra','dec','phot_g_mean_mag','ruwe','parallax'])+'\n')
  case_counts[tic]=count
print(json.dumps({'scope':'ARCHIVED_REFERENCE_EPOCH_CONES_NOT_ACTUAL_WORKER_FETCH','inputs':pins,'counts':case_counts,'preparedSha256':hashlib.sha256(Path('ARCHIVED_CONES.tsv').read_bytes()).hexdigest()},sort_keys=True))

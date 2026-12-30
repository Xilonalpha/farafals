import json,pathlib,hashlib,math
p=pathlib.Path(__file__).parent
plan=json.loads((p/'PLAN.json').read_bytes());b=(p.parent/'dvr-metadata/SPOC_DVR_RESULT.json').read_bytes();assert hashlib.sha256(b).hexdigest()==plan['catalogue_sha256'];o=json.loads(b);assert not o['protected_access']
for dataset,tic in [(2,'231717326'),(3,'231717326'),(4,'259377017')]:
 a=[e for e in o['events']if e['tic']==tic and e['sector']==97]
 assert len(a)==(1 if dataset!=4 else 3)
 for e in sorted(a,key=lambda x:x['tce']):
  f=e['fit'];per=f['orbitalPeriodDays']['value'];epoch=f['transitEpochBtjd']['value'];hours=f['transitDurationHours']['value'];assert all(math.isfinite(x)and x>0 for x in (per,epoch,hours))and hours<6*per
  print(dataset,e['tce'],repr(per),repr(epoch),repr(hours),sep='\t')

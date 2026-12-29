import csv,collections,gzip,hashlib,io,json,pathlib,re
p=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest();raw=(p/'CATALOG_FRAME_PLAN.json').read_bytes();assert H(raw)=='a84bf32f14b826065a37102144064faa18cf3f789f0aa18ed935e18a4ac20184';plan=json.loads(raw);w=(p/'PRIVATE_DEVELOPMENT_EXCLUDED_WITNESS.json').read_bytes();assert H(w)==plan['witness_sha256'];ids={t for _,_,t in json.loads(w)};assert len(ids)==756
r=json.loads((p/'CATALOG_ACQUISITION.json').read_bytes());tables={};matching=set();output={}
for table in plan['tables']:
 meta={x['kind']:x for x in r if x['table']==table};
 if set(meta)!={'count','rows'} or not all(v.get('status')==200 and v.get('complete_transfer') for v in meta.values()):output[table]={'status':'UNAVAILABLE_NOT_NEGATIVE'};continue
 def read(kind):
  b=(p/'catalogue-raw'/f'{table}-{kind}.csv').read_bytes();assert H(b)==meta[kind]['sha256'] and len(b)==meta[kind]['bytes'];return list(csv.DictReader(io.StringIO(b.decode())))
 n=int(read('count')[0]['n']);rows=read('rows');assert len(rows)==n and all(None not in x for x in rows)
 if table=='toi':
  assert len({x['toi'] for x in rows})==n
  hits=[x for x in rows if x['tid'] and int(x['tid']) in ids];m={int(x['tid']) for x in hits};counts=collections.Counter(x['tfopwg_disp'] or 'MISSING' for x in hits);label='disposition_counts'
 else:
  assert len({x['pl_name'] for x in rows})==n
  def tid(x):
   if not x:return None
   m=re.fullmatch(r'TIC\s+(\d+)',x.strip(),re.I);assert m;return int(m[1])
  hits=[x for x in rows if tid(x['tic_id']) in ids];m={tid(x['tic_id']) for x in hits};counts=collections.Counter(x['tran_flag'] or 'MISSING' for x in hits);label='transit_flag_counts'
 output[table]={'status':'COMPLETE_COUNT_MATCHED','full_rows':n,'matched_candidate_hosts':len(m),'matched_events':len(hits),label:dict(counts),'count_sha256':meta['count']['sha256'],'rows_sha256':meta['rows']['sha256']};matching|=m
a=p.parent/'exofop-crossmission-identity';cross={};mapping={}
for ns,name,sha,col in [('KIC','keplerticxmatch_20210831.csv.gz','9b1848b6d8419fcdb949965be21b63a4aea9c3b86c6bb02dd477084306370733','kic'),('EPIC','k2ticxmatch_20210831.csv.gz','b45566820464f76e2f8a02be9f67088663c57c7661c5591cf41dc9fe1ce59ffc','epic')]:
 f=a/name;assert H(f.read_bytes())==sha;map=collections.defaultdict(set)
 with gzip.open(f,'rt') as s:
  for x in csv.DictReader(s):
   if x['tid'] and int(x['tid']) in ids:map[int(x['tid'])].add(int(x[col]))
 cross[ns]={'candidate_hosts':len(map),'ambiguous_hosts':sum(len(v)>1 for v in map.values())};mapping[ns]=map
b=(a/'KOI_ROWS.csv').read_bytes();assert H(b)=='4abac1461047879eac7f70162b2d01d5aff886dd11dd5cddc4945f69704e16ba';rows=list(csv.DictReader(io.StringIO(b.decode())));assert len(rows)==len({x['kepoi_name'] for x in rows})==9564
hits=[(t,x) for t,ks in mapping['KIC'].items() for x in rows if int(x['kepid']) in ks];ku={t for t,x in hits};matching|=ku
output['KOI']={'full_rows':len(rows),'candidate_matched_hosts':len(ku),'candidate_matched_events':len({x['kepoi_name'] for t,x in hits}),'events_by_disposition':dict(collections.Counter(x['koi_disposition'] for t,x in hits)),'rows_sha256':H(b)}
print(json.dumps({'scope':plan['scope'],'plan_sha256':H(raw),'witness_count':len(ids),'catalog_tables':output,'crossmission_candidate_aliases':cross,'distinct_witness_hosts_with_catalog_event_or_candidate_association':len(matching),'witness_unchanged':True,'protected_roster_access':False,'photometry_access':False,'external_private_ID_requests':0,'catalog_absence_not_null':True,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))

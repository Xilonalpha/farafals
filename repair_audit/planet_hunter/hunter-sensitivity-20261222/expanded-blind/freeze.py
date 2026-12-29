import collections,gzip,hashlib,json,pathlib,re,sys
root=pathlib.Path(sys.argv[1])
out=pathlib.Path(sys.argv[2])
prev={40047077,55604005,197880776,403912748,295391187,350332541}
# Explicit prior observational TICs from product filenames, TIC identifiers,
# first numeric TSV/CSV fields, and JSON key "tic". Conservative extra exclusions.
for f in root.glob('repair_audit/**/*'):
 if not f.is_file() or f.suffix not in ('.md','.tsv','.csv','.json','.txt','.log','.py','.kt'):continue
 try:
  if f.stat().st_size>30_000_000:continue
  t=f.read_text(errors='replace')
 except OSError:continue
 for m in re.finditer(r'-s\d{4}-(\d{16})-|\bTIC\s*[-:]?\s*(\d{1,16})|"tic(?:Id|_id)?"\s*:\s*"?\s*(?:TIC\s+)?(\d{1,16})|(?m:^\s*(\d{5,16})[\t,])',t,re.I):
  prev.add(int(next(s for s in m.groups() if s)))
sides={'SOUTH_3_30':((3,4),(5,30)),'SOUTH_9_12':((9,10),(11,12))}
wanted={s for groups in sides.values() for g in groups for s in g}
rows={s:collections.defaultdict(set) for s in wanted}
r=re.compile(r'tess\d{13}-s(\d{4})-(\d{16})-\d{4}-s_lc\.fits')
d=hashlib.sha256()
for p in sorted(root.glob('app/src/main/resources/tess120/*.gz')):
 d.update(p.name.encode()+b'\0'+hashlib.sha256(p.read_bytes()).digest())
 with gzip.open(p,'rt')as f:
  for line in f:
   m=r.fullmatch(line.strip())
   if m and int(m[1]) in wanted:rows[int(m[1])][int(m[2])].add(m[0])
sets={s:{k for k,v in m.items()if k>0 and len(v)==1}for s,m in rows.items()}
excluded='\n'.join(map(str,sorted(prev)))+'\n';(out/'prior-excluded.txt').write_text(excluded)
roster=[]
for name,(a,b) in sides.items():
 old=set.intersection(*(sets[s] for s in a+b))
 extra=(set.union(*(sets[s] for s in a)) & set.union(*(sets[s] for s in b)))-old-prev
 rank=lambda t:hashlib.sha256(f'SINTESYS_AB_EXPANSION_BLIND_V2_20261222|{name}|{t}'.encode()).hexdigest()
 for tic in sorted(extra,key=rank)[:2]:
  roster.append(dict(pair=name,tic=tic,shaRank=rank(tic),A=[next(iter(rows[s][tic]))for s in a if tic in sets[s]],B=[next(iter(rows[s][tic]))for s in b if tic in sets[s]],eligibleMetadata=len(extra)))
manifest=dict(scope='FROZEN_METADATA_ONLY_NOT_CATALOGUE_OR_FLUX_SELECTED',sourceDigest=d.hexdigest(),priorExclusionDigest=hashlib.sha256(excluded.encode()).hexdigest(),priorExcludedCount=len(prev),roster=roster)
raw=json.dumps(manifest,indent=2,sort_keys=True)+'\n';(out/'roster.json').write_text(raw);print(raw);print('roster_sha256',hashlib.sha256(raw.encode()).hexdigest())

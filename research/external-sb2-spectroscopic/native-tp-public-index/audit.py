"""Parse official shell scripts as *data*, never execute them; public metadata only."""
import collections,gzip,hashlib,json,pathlib,re,sqlite3
P=pathlib.Path(__file__).parent;R=P.parent;B=R.parent;H=lambda b:hashlib.sha256(b).hexdigest()
plan=json.loads((P/'PLAN.json').read_bytes());rec=json.loads((P/'ACQUISITION.json').read_bytes())
r=(R/'LOCAL_PUBLIC_CROSS_ERA_FRAME.json').read_bytes();assert H(r)==plan['public_frame_sha256'];j=json.loads(r);assert len(j)==137
f=(R/'LOCAL_FROZEN_SB2_FRAME.json').read_bytes();assert H(f)=='b9179a6fde4cc0135fc4157742769ba2d93c9d736cbf3d688ea68588a8483977';frozen={x['tic']for x in json.loads(f)};assert len(frozen)==135
pair=tuple(plan['selected_sectors']);c=collections.Counter()
for row in j:
 g=row['planned_geometry']
 for a in g:
  for b in g:
   if a[0]<=54<b[0]:c[a[0],b[0]]+=1
assert min(c,key=lambda x:(-c[x],x))==pair and c[pair]==15
# Full public original CAOM metadata; no protected roster read.
raw=(R/'public-identity-qualification/CAOM_RESPONSE.json').read_bytes();assert H(raw)=='030a8b030f157c17f1355d9d6f262354de06f1b3d692307ebd89bebeb4e42196'
q=json.loads(raw);assert q['status']=='COMPLETE'and len(q['data'])==1757
caom=collections.defaultdict(list)
for row in q['data']:
 m=re.fullmatch(r'tess\d{13}-s(\d{4})-(\d{16})-\d{4}-s',row['obs_id'])
 if m and row['provenance_name']=='SPOC'and row['t_exptime']==120:
  s,t=map(int,m.groups());assert int(row['target_name'].removeprefix('TIC '))==t
  caom[s,t].append(row['obs_id'])
# Reuse original pinned LC public index for both sectors.
ap=(B/'public-precision-frame/NATIVE_FRAME_ACQUISITION.json').read_bytes();assert H(ap)=='b902bf8a18b182dd8822dbf551a250a7b08b47bde445e6086f73815632cf94f4';ac=json.loads(ap)
lcpat=re.compile(r'(tess\d{13}-s(\d{4})-(\d{16})-\d{4}-s)_lc\.fits')
tp_pat=re.compile(r'curl -C - -L -o (tess\d{13}-s(\d{4})-(\d{16})-\d{4}-s)_tp\.fits https://mast\.stsci\.edu/api/v0\.1/Download/file/\?uri=mast:TESS/product/\1_tp\.fits')
# Index shards are by archive partition, NOT sector. Filter exact filenames over all 100 pinned shards.
lc=collections.defaultdict(dict);native_total=0
for a0 in ac['all_receipts']:
 bz=(B/'public-precision-frame/native-index-raw'/a0['name']).read_bytes();assert H(bz)==a0['sha256']and hashlib.sha1(f'blob {len(bz)}\0'.encode()+bz).hexdigest()==a0['expected_git_sha']
 for line in gzip.decompress(bz).decode('ascii').splitlines():
  m=lcpat.fullmatch(line);assert m;stem,sec,t=m.groups();s=int(sec);native_total+=1
  if s in pair:
   assert stem not in lc[s];lc[s][stem]=int(t)
assert native_total==1644081 and set(lc)==set(pair)
tp={};summary={};db=sqlite3.connect(':memory:');db.executescript('create table tp(s integer,t integer,stem text,primary key(s,stem));create table lc(s integer,t integer,stem text,primary key(s,stem));')
for a in rec['receipts']:
 s=a['sector'];assert a['http']==200 and a['outcome']=='PUBLIC_INDEX_BYTES_RETAINED'
 b=(P/f'S{s}.sh.txt').read_bytes();assert H(b)==a['sha256']and len(b)==a['bytes']==int(a['length'])
 lines=b.decode('ascii').splitlines();assert lines[0]=='#!/bin/sh' and len(lines)>1
 rows={}
 for line in lines[1:]:
  m=tp_pat.fullmatch(line);assert m,(s,'unknown line')
  stem,sec,t=m.groups();assert int(sec)==s and stem not in rows;rows[stem]=int(t)
 tp[s]=rows
 lrows=lc[s]
 db.executemany('insert into tp values (?,?,?)',[(s,t,stem)for stem,t in rows.items()])
 db.executemany('insert into lc values (?,?,?)',[(s,t,stem)for stem,t in lrows.items()])
 exact=rows.keys()&lrows.keys();assert all(rows[x]==lrows[x]for x in exact)
 assert db.execute('select count(*) from tp join lc using(s,t,stem) where s=?',(s,)).fetchone()[0]==len(exact)
 summary[str(s)]={'official_TP_rows':len(rows),'pinned_LC_rows':len(lrows),'same_stem_rows':len(exact),'TP_only':len(rows.keys()-lrows.keys()),'LC_only':len(lrows.keys()-rows.keys()),'unique_TP_TIC':len(set(rows.values())),'unique_LC_TIC':len(set(lrows.values()))}
assert set(tp)==set(lc)==set(pair)
candidates=[]
for row in j:
 t=row['tic'];ge={a[0]:a for a in row['planned_geometry']}
 if not all(s in ge for s in pair):continue
 visits=[]
 for s in pair:
  cs=caom[s,t];p0=[x for x,v in tp[s].items()if v==t];l0=[x for x,v in lc[s].items()if v==t]
  if len(cs)==len(p0)==len(l0)==1 and cs==p0==l0:visits.append(dict(sector=s,stem=cs[0],detector=ge[s][1:]))
 candidates.append({'tic':t,'both_exact':len(visits)==2,'visits':visits})
assert len(candidates)==15
both=[x for x in candidates if x['both_exact']];keep=[x for x in both if x['tic']in frozen]
# Local public metadata witness; sorted by public identifier only, not outcomes or protected membership.
v=json.dumps(sorted(both,key=lambda x:x['tic']),sort_keys=True,separators=(',',':')).encode();(P/'LOCAL_PUBLIC_EXACT_PRODUCT_PAIRS.json').write_bytes(v)
out={'scope':'WHOLE_PUBLIC_SECTOR_TP_INDEX_EXACT_FILENAME_PROVENANCE_ONLY','selected_sectors':list(pair),'sector_counts':summary,'native_index_rows_checked':native_total,'public_geo_pair_hosts':len(candidates),'public_exact_both_LC_TP_CAOM_pairs':len(both),'previous_frozen135_exact_pair_hosts':len(keep),'local_public_witness_sha256':H(v),'acquisition_sha256':H((P/'ACQUISITION.json').read_bytes()),'sqlite_parity':True,'scripts_executed':False,'original_FITS_bytes_verified':False,'photometry_access':False,'protected_access':False,'cohort_released':False,'independent_nulls_certified':0,'FAP':None,'FPP':None,'NFPP':None}
print(json.dumps(out,sort_keys=True,indent=2))

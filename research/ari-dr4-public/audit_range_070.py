"""Combine previously verified full tiles with thirty cumulative partial-column tiles; verify every retained range."""
import pathlib,json,hashlib,collections,sqlite3
import numpy as np,pyarrow as pa,pyarrow.parquet as pq,pyarrow.compute as pc
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest()
raw=(P/'RECEIPTS_040.json').read_bytes();assert H(raw)=='a7a1667670d50adccaca82c4d98b85bc992b1c6f5c845d7e55c320bac4c54b5c'
old=json.loads(raw);middle_raw=(P/'RECEIPTS_RANGE_050.json').read_bytes();assert H(middle_raw)=='50558d0fc1686c86373ba9342cd4899d7dcc853f7d2e291e9688830690c82548';middle=json.loads(middle_raw);new=json.loads((P/'RECEIPTS_RANGE_070.json').read_text());plan=json.loads((P/'FROZEN_PUBLIC_TILE_PLAN_070.json').read_text());assert len(old)==80 and len(middle)==20 and len(new)==40 and len(plan['files'])==140
b=(P/'../public-sector-gaia-source/PUBLIC_S99_S100_NOMINAL_GAIA_MAP.json').read_bytes();assert H(b)=='8d45d30140f710f7b1d992b110e88859c95a7b56ca6c2bca6fe9e9e9d46683b0';x=json.loads(b);ids={int(z)for r in x for z in r['dr3']};assert len(ids)==5515
aliases=pa.array(sorted(ids),type=pa.int64());idarr=np.array(sorted(ids),dtype=np.int64)
cols=['source_id','dr3_source_id','probable_match'];forward=[];eb=set();counts=collections.Counter();nominal=set()
# Exact nominal HEALPix region membership, no global reverse assumption.
for i in ids:
 hp=i>>35;top=hp>>24; ds='0123456789AB'[top]+''.join(str((hp>>s)&3)for s in range(22,-1,-2))
 if any(ds.startswith(reg) for reg in plan['selected_regions']):nominal.add(i)
assert len(nominal)==3764
for i,r in enumerate(old+middle+new):
 q=plan['files'][i];assert (r['region'],r['kind'])==(q['region'],q['kind'])
 k=r['kind'];reg=r['region'];partial=i>=80 and k=='Dr3Neighbourhood';f=(P if i<80 else P/('ranges_050' if i<100 else 'ranges_070'))/(r['file']+('.sparse' if partial else ''))
 if partial:
  assert r['full_md5_verified'] is False and r['provider_md5']==q['md5'] and f.stat().st_size==q['bytes']
  with f.open('rb') as z:
   for a in r['ranges']:
    assert a['etag_matches_official_md5'];z.seek(a['start']);data=z.read(a['bytes']);assert len(data)==a['bytes'] and H(data)==a['sha256']
  pf=pq.ParquetFile(f)
  # prove all selected column chunks and header/footer covered by authenticated saved bytes.
  spans=sorted((a['start'],a['end'])for a in r['ranges']);merged=[]
  for s,e in spans:
   if merged and s<=merged[-1][1]+1:merged[-1]=(merged[-1][0],max(e,merged[-1][1]))
   else:merged.append((s,e))
  def covered(s,e):return any(a<=s<=e<=b for a,b in merged)
  with f.open('rb') as z:
   z.seek(-8,2);tail=z.read(8);assert tail[-4:]==b'PAR1';footer=int.from_bytes(tail[:4],'little')
  assert covered(0,3) and covered(q['bytes']-footer-8,q['bytes']-1)
  for j in range(pf.num_row_groups):
   rg=pf.metadata.row_group(j)
   for c in [rg.column(t)for t in range(rg.num_columns) if rg.column(t).path_in_schema in cols]:
    s=min(v for v in [c.data_page_offset,c.dictionary_page_offset]if v is not None and v>=0);assert covered(s,s+c.total_compressed_size-1)
 else:
  assert f.stat().st_size==q['bytes'];raw=f.read_bytes();assert H(raw)==r['sha256'] and hashlib.md5(raw).hexdigest()==q['md5']
 t=pq.ParquetFile(f).read(columns=cols if k=='Dr3Neighbourhood' else ['source_id']);si=t['source_id'].to_numpy();assert t.schema.field('source_id').type==pa.int64() and t['source_id'].null_count==0;hp=si>>35;level=len(reg)-1;prefix=int(reg[0],16)
 for digit in reg[1:]:prefix=prefix*4+int(digit)
 assert np.all(si>0) and np.all((hp>>(2*(12-level)))==prefix);counts[k]+=len(t)
 if k=='Dr3Neighbourhood':
  zi=t['dr3_source_id'].to_numpy();m=np.isin(zi,idarr);filtered=t.filter(pc.is_in(t['dr3_source_id'],value_set=aliases));assert int(m.sum())==len(filtered);assert np.array_equal(si[m],filtered['source_id'].to_numpy());forward.extend(filtered.to_pylist())
 else:
  st=set(map(int,si));assert len(st)==len(si) and not (eb&st);eb.update(st)
prob=collections.defaultdict(set)
for z in forward:
 if z['probable_match'] is True:prob[z['dr3_source_id']].add(z['source_id'])
ebpos={i for i,s in prob.items()if s&eb}
con=sqlite3.connect(':memory:');con.execute('create table j(dr3 integer,dr4 integer,prob integer)');con.executemany('insert into j values(?,?,?)',[(z['dr3_source_id'],z['source_id'],int(z['probable_match'] is True))for z in forward]);con.execute('create table e(dr4 integer primary key)');con.executemany('insert into e values(?)',[(s,)for s in eb]);assert {i for i, in con.execute('select distinct dr3 from j join e using(dr4) where prob=1')}==ebpos;assert dict(con.execute('select dr3,count(distinct dr4) from j where prob=1 group by dr3'))=={i:len(s)for i,s in prob.items()}
nominal_pro=set(prob)&nominal;unique={i:next(iter(s))for i,s in prob.items()if len(s)==1}
previous=P/'../public-s99-s100-catalog-adjudication/audit.py';raw=previous.read_text();assert H(raw.encode())=='21b48e0485cbd9726508f0f33dd52f563c24111c0a6b1b0b6cead85b30b48fb4';ns={'__file__':str(previous.resolve())};exec(compile(raw[:raw.index('result={};')],str(previous),'exec'),ns)
public_tic_by_dr3={int(r['dr3'][0]):int(r['requested_tic'])for r in x if len(r['dr3'])==1};E={public_tic_by_dr3[i]for i in ebpos};oldflags=set.union(*ns['flags'].values())
out={'scope':'MIXED_FULL_MD5_AND_ETAG_BOUND_PARTIAL_COLUMN_PUBLIC_QUALIFICATION_NOT_NULL_CERTIFICATION','full_files':110,'partial_neighbourhood_files':30,'new_actual_transfer_bytes':sum(r['transfer_bytes']for r in new),'new_full_size_bytes':sum(r['expected_full_bytes']for r in new),'nominal_aliases':len(nominal),'public_any_link':len({z['dr3_source_id']for z in forward}),'public_links':len(forward),'local_probable':len(prob),'nominal_local_probable':len(nominal_pro),'outside_nominal_local_probable':len(set(prob)-nominal),'nominal_without_local_probable':len(nominal-nominal_pro),'local_unique_probable':len(unique),'local_multiple_probable':sum(len(v)>1 for v in prob.values()),'unique_changed_ids':sum(i!=s for i,s in unique.items()),'EB_candidate_aliases':len(ebpos),'EB_candidate_new_prior_flags':len(E-oldflags),'EB_candidate_new_prior_noTCE_no_warning':len((E&ns['good'])-oldflags),'raw_rows':dict(counts),'independent_nulls_certified':0,'FAP':None,'FPP':None,'NFPP':None}
# Apply only previously established historical-search and CDPP strata; no selection.
nts={public_tic_by_dr3[i] for i in nominal};pts={public_tic_by_dr3[i]for i in nominal_pro}
out['previous_public_strata']={}
for key,st in sorted(ns['strata'].items()):
 local=st&nts;matched=st&pts
 out['previous_public_strata'][key]={'public_frame_count':len(st),'nominal_region_covered':len(local),'locally_probable':len(matched),'locally_probable_with_prior_four_flags':len(matched&oldflags),'locally_probable_with_gaia_eb_candidate':len(matched&E),'locally_probable_without_any_five_catalogue_flags':len(matched-oldflags-E)}
# All reverse links for the matched DR4 source IDs in their complete region columns.
dr4={s for v in prob.values()for s in v};darr=np.array(sorted(dr4),dtype=np.int64);dpa=pa.array(darr,type=pa.int64());rev=[]
for i,r in enumerate(old+middle+new):
 if r['kind']!='Dr3Neighbourhood':continue
 f=(P if i<80 else P/('ranges_050' if i<100 else 'ranges_070'))/(r['file']+('.sparse' if i>=80 else ''))
 t=pq.ParquetFile(f).read(columns=cols);m=np.isin(t['source_id'].to_numpy(),darr);q=t.filter(pc.is_in(t['source_id'],value_set=dpa));assert int(m.sum())==len(q);rev.extend(q.to_pylist())
allrev=collections.defaultdict(set);pr=collections.defaultdict(set)
for z in rev:
 allrev[z['source_id']].add(z['dr3_source_id'])
 if z['probable_match'] is True:pr[z['source_id']].add(z['dr3_source_id'])
assert set(allrev)==set(pr)==dr4
con.execute('create table r(dr4 integer,dr3 integer,prob integer)');con.executemany('insert into r values(?,?,?)',[(z['source_id'],z['dr3_source_id'],int(z['probable_match'] is True))for z in rev]);assert dict(con.execute('select dr4,count(distinct dr3) from r group by dr4'))=={k:len(v)for k,v in allrev.items()};assert dict(con.execute('select dr4,count(distinct dr3) from r where prob=1 group by dr4'))=={k:len(v)for k,v in pr.items()}
out['reverse']={'distinct_dr4':len(dr4),'reverse_rows':len(rev),'multiple_links':sum(len(v)>1 for v in allrev.values()),'multiple_probable_links':sum(len(v)>1 for v in pr.values()),'outside_public_any_link':sum(bool(v-ids)for v in allrev.values()),'outside_public_probable_link':sum(bool(v-ids)for v in pr.values()),'public_aliases_minus_distinct_dr4':sum(len(s)for s in prob.values())-len(dr4)}
print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))

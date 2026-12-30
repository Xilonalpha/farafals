"""Reverse DR4-to-DR3 identity ambiguity on already complete official public tiles."""
import pathlib,json,hashlib,collections,sqlite3
import numpy as np,pyarrow as pa,pyarrow.parquet as pq,pyarrow.compute as pc
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest()
raw=(P/'RECEIPTS_040.json').read_bytes();assert H(raw)=='a7a1667670d50adccaca82c4d98b85bc992b1c6f5c845d7e55c320bac4c54b5c'
recs=[r for r in json.loads(raw) if r['kind']=='Dr3Neighbourhood'];assert len(recs)==40
b=(P/'../public-sector-gaia-source/PUBLIC_S99_S100_NOMINAL_GAIA_MAP.json').read_bytes();assert H(b)=='8d45d30140f710f7b1d992b110e88859c95a7b56ca6c2bca6fe9e9e9d46683b0';ids={int(z)for r in json.loads(b)for z in r['dr3']};assert len(ids)==5515
aliases=pa.array(sorted(ids),type=pa.int64())
cols=['source_id','dr3_source_id','angular_distance','magnitude_difference','proper_motion_propagation','probable_match'];forward=[]
for r in recs:
 f=P/r['file'];assert f.stat().st_size==r['bytes'];assert H(f.read_bytes())==r['sha256']
 t=pq.read_table(f,columns=cols);forward.extend(t.filter(pc.is_in(t['dr3_source_id'],value_set=aliases)).to_pylist())
prob=collections.defaultdict(set)
for z in forward:
 if z['probable_match'] is True:prob[z['dr3_source_id']].add(z['source_id'])
assert len(prob)==2854 and all(len(s)==1 for s in prob.values())
back_dr4={next(iter(v))for v in prob.values()};back_ids=pa.array(sorted(back_dr4),type=pa.int64());reverse=[];checked=0
for r in recs:
 t=pq.read_table(P/r['file'],columns=cols);checked+=len(t)
 q=t.filter(pc.is_in(t['source_id'],value_set=back_ids))
 si=t['source_id'].to_numpy();assert np.isin(si,np.array(sorted(back_dr4),dtype=np.int64)).sum()==len(q)
 reverse.extend(q.to_pylist())
assert checked==52768308
by=collections.defaultdict(list)
for z in reverse:by[z['source_id']].append(z)
assert set(by)==back_dr4
sets={k:{z['dr3_source_id']for z in a} for k,a in by.items()}
probs={k:{z['dr3_source_id']for z in a if z['probable_match'] is True}for k,a in by.items()}
assert all(probs[k] for k in by)
# exact relational comparison
con=sqlite3.connect(':memory:');con.execute('create table links(dr4 integer,dr3 integer,prob integer)')
con.executemany('insert into links values(?,?,?)',[(z['source_id'],z['dr3_source_id'],int(z['probable_match'] is True))for z in reverse])
q=dict(con.execute('select dr4,count(distinct dr3) from links group by dr4'));assert q=={k:len(v)for k,v in sets.items()}
q=dict(con.execute('select dr4,count(distinct dr3) from links where prob=1 group by dr4'));assert q=={k:len(v)for k,v in probs.items()}
primary=[z for z in reverse if z['dr3_source_id'] in ids and z['probable_match'] is True]
def stat(rows,k):
 a=np.array([z[k] for z in rows if z[k] is not None and np.isfinite(z[k])],dtype=float);return {'n':len(a),'min':float(a.min()),'median':float(np.median(a)),'p95':float(np.quantile(a,.95)),'max':float(a.max())} if len(a) else None
out={'scope':'COMPLETE_REVERSE_LINKS_FOR_DR4_IDS_IN_40_ADMITTED_TILES_NOT_GLOBAL_FORWARD_CERTIFICATION','public_forward_probable_aliases':len(prob),'distinct_associated_dr4_sources':len(back_dr4),'reverse_rows':len(reverse),'dr4_with_multiple_dr3_links':sum(len(v)>1 for v in sets.values()),'dr4_with_multiple_probable_dr3_links':sum(len(v)>1 for v in probs.values()),'dr4_with_nonpublic_probable_dr3_link':sum(bool(v-ids)for v in probs.values()),'dr4_with_nonpublic_any_dr3_link':sum(bool(v-ids)for v in sets.values()),'public_alias_collisions_same_dr4':len(prob)-len(back_dr4),'reverse_link_count_histogram':dict(sorted(collections.Counter(map(len,sets.values())).items())),'reverse_probable_count_histogram':dict(sorted(collections.Counter(map(len,probs.values())).items())),'primary_angular_distance_catalogue_units':stat(primary,'angular_distance'),'primary_magnitude_difference_catalogue_units':stat(primary,'magnitude_difference'),'rows_checked':checked,'independent_nulls_certified':0,'FAP':None,'FPP':None,'NFPP':None}
print(json.dumps(out,sort_keys=True,indent=2,allow_nan=False))

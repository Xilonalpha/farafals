import json,hashlib,collections,re,pathlib,sqlite3,math,csv
import pyarrow.parquet as pq,pyarrow.compute as pc,pyarrow as pa,numpy as np
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest();src=P/'../public-sector-gaia-source/PUBLIC_S99_S100_NOMINAL_GAIA_MAP.json';b=src.read_bytes();assert H(b)=='8d45d30140f710f7b1d992b110e88859c95a7b56ca6c2bca6fe9e9e9d46683b0';x=json.loads(b);assert len(x)==5578;ids={int(z)for r in x for z in r['dr3']};assert len(ids)==5515
plan=json.loads((P/'FROZEN_PUBLIC_TILE_PLAN_020.json').read_text());recs=json.loads((P/'RECEIPTS_020.json').read_text());assert len(recs)==len(plan['files'])==40
meta={}
for kind in ['Dr3Neighbourhood','VariEclipsingBinary']:
 size={p:int(n)for p,n in (l.rstrip().split('\t')for l in (P/(kind+'_data_file_sizes.txt')).open())};md5={p:h for h,p in (l.split()for l in (P/(kind+'_MD5SUM.txt')).open())};assert size.keys()==md5.keys() and len(size)==1788;meta[kind]={re.search(r'region=([0-9A-B]+)',p).group(1):(p,size[p],md5[p])for p in size}
counts=collections.Counter();mapping={}
for i in ids:
 hp=i>>35;top=hp>>24; ds='0123456789AB'[top]+''.join(str((hp>>s)&3)for s in range(22,-1,-2));m=[p for p in meta['Dr3Neighbourhood'] if ds.startswith(p)];assert len(m)==1;mapping[i]=m[0];counts[m[0]]+=1
regions=sorted(counts,key=lambda p:(-counts[p],p))[:20];assert regions==plan['selected_regions'];nominal={i for i in ids if mapping[i]in regions};assert len(nominal)==plan['public_aliases_nominal_region']
joins=[];eb=[];rawcounts=collections.Counter();tile_check=0;aliases=pa.array(sorted(ids),type=pa.int64());id_numpy=np.array(sorted(ids),dtype=np.int64)
for r in recs:
 k=r['kind'];reg=r['region'];rel,n,md=meta[k][reg];assert pathlib.Path(rel).name==r['file'] and n==r['bytes'] and md==r['md5'];b=(P/r['file']).read_bytes();assert len(b)==n and H(b)==r['sha256'] and hashlib.md5(b).hexdigest()==md
 cols=['source_id','dr3_source_id','angular_distance','magnitude_difference','proper_motion_propagation','probable_match'] if k=='Dr3Neighbourhood' else ['source_id','frequency','global_ranking','classification_score','sample_classification'];file=pq.ParquetFile(P/r['file']);assert b'IVOA.VOTable-Parquet.content' in file.schema_arrow.metadata;table=file.read(columns=cols);assert table.schema.field('source_id').type==pa.int64() and table['source_id'].null_count==0;rawcounts[k]+=len(table)
 si=table['source_id'].to_numpy();assert np.all(si>0);hp=si>>35;level=len(reg)-1;prefix=int(reg[0],16)
 for digit in reg[1:]:prefix=prefix*4+int(digit)
 assert np.all((hp>>(2*(12-level)))==prefix);tile_check+=len(table)
 if k=='Dr3Neighbourhood':
  assert table.schema.field('dr3_source_id').type==pa.int64();m=pc.is_in(table['dr3_source_id'],value_set=aliases);selected=table.filter(m);assert table['dr3_source_id'].null_count==0;zi=table['dr3_source_id'].to_numpy();np_mask=np.isin(zi,id_numpy);assert int(np_mask.sum())==len(selected);assert np.array_equal(si[np_mask],selected['source_id'].to_numpy());joins.extend(selected.to_pylist())
 else:eb.extend(table.to_pylist())
assert len({r['source_id'] for r in eb})==len(eb)
by=collections.defaultdict(list);ebmap={r['source_id']:r for r in eb}
for row in joins:by[row['dr3_source_id']].append(row)
prob={i:{r['source_id'] for r in rr if r['probable_match'] is True}for i,rr in by.items()};anyprob={i for i,s in prob.items()if s};unique={i:next(iter(s))for i,s in prob.items()if len(s)==1};multi={i for i,s in prob.items()if len(s)>1};ebpos={i for i,s in prob.items()if s&ebmap.keys()};ebmatched=[ebmap[s] for s in sorted({s for i in ebpos for s in prob[i] if s in ebmap})];
# independent SQLite relational counts and integer-only joins on exact IDs
con=sqlite3.connect(':memory:');con.execute('create table j(dr3 integer,dr4 integer,prob int)');con.executemany('insert into j values(?,?,?)',[(r['dr3_source_id'],r['source_id'],int(r['probable_match'] is True))for r in joins]);con.execute('create table e(dr4 integer primary key)');con.executemany('insert into e values(?)',[(r['source_id'],)for r in eb]);assert set(con.execute('select distinct dr3 from j where prob=1').fetchall())=={(i,)for i in anyprob};assert {i for i, in con.execute('select distinct dr3 from j join e using(dr4) where prob=1')}==ebpos
assert con.execute('select count(*) from (select dr3 from j where prob=1 group by dr3 having count(distinct dr4)>1)').fetchone()[0]==len(multi)
out={'scope':'PARTIAL_PUBLIC_DR4_METADATA_POSITIVE_MATCHES_ONLY_NOT_NULL_CERTIFICATION','public_nominal_gaia_dr3_aliases':len(ids),'regions_examined':regions,'nominal_public_aliases_in_regions':len(nominal),'complete_original_files':len(recs),'download_bytes':sum(r['bytes']for r in recs),'raw_rows':dict(rawcounts),'source_id_partition_checks':tile_check,'public_dr3_neighbour_rows':len(joins),'public_dr3_aliases_with_any_local_link':len(by),'local_probable_aliases':len(anyprob),'nominal_local_probable_aliases':len(nominal&anyprob),'nominal_without_local_probable_alias':len(nominal-anyprob),'outside_nominal_with_local_probable_alias':len(anyprob-nominal),'locally_unique_probable_DR4':len(unique),'locally_multiple_probable_DR4':len(multi),'locally_unique_id_changed':sum(i!=s for i,s in unique.items()),'locally_unique_id_unchanged':sum(i==s for i,s in unique.items()),'DR4_EB_candidate_public_DR3_aliases':len(ebpos),'DR4_EB_candidate_distinct_DR4_sources':len(ebmatched),'EB_candidate_classes':dict(collections.Counter(r['sample_classification']or'NULL' for r in ebmatched)),'source_coverage_not_global':True,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None}
# Cross-check only the already verified public four-catalogue metadata, no protected subset.
previous=P/'../public-s99-s100-catalog-adjudication/audit.py';raw=previous.read_text();assert H(raw.encode())=='21b48e0485cbd9726508f0f33dd52f563c24111c0a6b1b0b6cead85b30b48fb4';ns={'__file__':str(previous.resolve())};exec(compile(raw[:raw.index('result={};')],str(previous),'exec'),ns)
public_tic_by_dr3={int(r['dr3'][0]):int(r['requested_tic'])for r in x if len(r['dr3'])==1};assert len(public_tic_by_dr3)==5515
E={public_tic_by_dr3[i]for i in ebpos};good=ns['good'];flags=ns['flags'];old=set.union(*flags.values());out['EB_candidates_in_prior_no_TCE_no_warning_public_stratum']=len(E&good);out['EB_candidates_not_in_any_prior_four_catalogues']=len(E-old);out['EB_candidates_new_flag_in_prior_no_TCE_no_warning_stratum']=len((E&good)-old);out['EB_candidates_in_previous_TESS_EB_catalogue']=len(E&flags['eb']);out['EB_candidate_prior_flags']={k:len(E&v)for k,v in sorted(flags.items())}
print(json.dumps(out,indent=2,sort_keys=True,allow_nan=False))

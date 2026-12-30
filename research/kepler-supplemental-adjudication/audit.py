import pathlib,json,csv,gzip,collections as C,hashlib,sqlite3,decimal,re
P=pathlib.Path(__file__).parent;R=P.parent;plan=json.loads((P/'PLAN.json').read_text());get=lambda n:(R/n).read_bytes()
for n,h in plan['pins'].items():assert hashlib.sha256(get(n)).hexdigest()==h,n
s=list(csv.DictReader(get('kepler-supplemental-adjudication/SUPPLEMENT.csv').decode().splitlines()));a=list(csv.DictReader(get('kepler-supplemental-adjudication/AUTOMATED.csv').decode().splitlines()));old=list(csv.DictReader(gzip.decompress(get('kepler-certified-fp-public/MAST_DR24_FP.csv.gz')).decode().splitlines(),delimiter='|'));assert (len(s),len(a),len(old))==(9564,8054,599)
D=decimal.Decimal;flags=['koi_fpflag_nt','koi_fpflag_ss','koi_fpflag_co','koi_fpflag_ec'];label=lambda r:r['koi_pdisposition'];archive=lambda r:r['koi_disposition'];key=lambda r:(int(r['kepid']),r['kepoi_name']);ids=lambda r:r['kepoi_name']
for rows in (s,a):assert len({ids(r)for r in rows})==len(rows) and all(re.fullmatch(r'K\d{5}\.\d{2}',ids(r))for r in rows)
S={key(r):r for r in s};A={key(r):r for r in a};sn={ids(r):int(r['kepid'])for r in s};an={ids(r):int(r['kepid'])for r in a}
assert not any(sn[k]!=an[k]for k in sn.keys()&an.keys());assert set(A)<=set(S)
all_s=C.Counter(label(r)for r in s);assert all_s=={'FALSE POSITIVE':4847,'CANDIDATE':4717};all_a=C.Counter(label(r)for r in a);print0=lambda x:dict(sorted(x.items()))
conf=C.Counter(f'{label(r)}|{archive(r)}'for r in s);transition=C.Counter(f'{label(A[k])}|{label(S[k])}'for k in A);orphan=C.Counter(label(S[k])for k in S.keys()-A.keys());fpc=C.defaultdict(C.Counter)
for r in s:
 l=label(r);bits=tuple(r[f]for f in flags);fpc[l]['rows']+=1
 if any(b not in ('0','1','')for b in bits):
  fpc[l]['invalid_flag_rows']+=1
  for n,b in zip(flags,bits):
   if b not in ('0','1',''):fpc[l][n+'_invalid_value_'+b]+=1
  continue
 for n,b in zip(flags,bits):fpc[l][n+'_set']+=b=='1';fpc[l][n+'_missing']+=b==''
 fpc[l]['no_flags_set']+=not any(b=='1'for b in bits);fpc[l]['multiple_flags_set']+=sum(b=='1'for b in bits)>1
 # Classes not certified from these flags; just descriptive disjoint patterns.
 fpc[l]['pattern_'+''.join(b or '?'for b in bits)]+=1
c=C.Counter();legacy_trans=C.Counter();maxres=D(0);db=sqlite3.connect(':memory:');db.execute('CREATE TABLE legacy(kic INTEGER,koi TEXT,PRIMARY KEY(kic,koi))');db.execute('CREATE TABLE sup(kic INTEGER,koi TEXT,mission TEXT,archive TEXT,PRIMARY KEY(kic,koi))');db.execute('CREATE TABLE auto(kic INTEGER,koi TEXT,mission TEXT,PRIMARY KEY(kic,koi))');db.executemany('INSERT INTO sup VALUES(?,?,?,?)',[(k[0],k[1],label(r),archive(r))for k,r in S.items()]);db.executemany('INSERT INTO auto VALUES(?,?,?)',[(k[0],k[1],label(r))for k,r in A.items()]);
for r in old:
 v=D(r['KOI'])*100;u=round(v);maxres=max(maxres,abs(v-u));assert abs(v-u)<D('.01');k=(int(r['Kepler_Id']),f'K{u//100:05d}.{u%100:02d}');db.execute('INSERT INTO legacy VALUES(?,?)',k)
 if k not in S:c['absent_exact_supplement']+=1;c['KIC_conflict']+=k[1]in sn;continue
 q=S[k];c['exact_supplement']+=1;c['mission_'+label(q)]+=1;c['archive_'+archive(q)]+=1
 if k in A:c['exact_automated']+=1;legacy_trans[f'{label(A[k])}|{label(q)}']+=1
 else:c['supplement_only']+=1
assert sum(c[x]for x in ('exact_supplement','absent_exact_supplement'))==599
sql={f'{a}|{b}':n for a,b,n in db.execute('SELECT a.mission,s.mission,COUNT(*) FROM auto a JOIN sup s USING(kic,koi) GROUP BY a.mission,s.mission')};assert sql==dict(transition)
sql2={f'{a}|{b}':n for a,b,n in db.execute('SELECT a.mission,s.mission,COUNT(*) FROM legacy l JOIN auto a USING(kic,koi) JOIN sup s USING(kic,koi) GROUP BY a.mission,s.mission')};assert sql2==dict(legacy_trans)
assert db.execute('SELECT COUNT(*) FROM legacy JOIN sup USING(kic,koi)').fetchone()[0]==c['exact_supplement'];assert db.execute('SELECT COUNT(*) FROM sup LEFT JOIN auto USING(kic,koi) WHERE auto.kic IS NULL').fetchone()[0]==sum(orphan.values())
print(json.dumps({'scope':plan['scope'],'supplement_rows':len(s),'automated_rows':len(a),'supplement_mission_counts':dict(all_s),'automated_mission_counts':dict(all_a),'supplement_mission_vs_archive':dict(conf),'exact_automated_to_supplement':dict(transition),'supplement_only':dict(orphan),'major_flag_patterns':{k:dict(v)for k,v in sorted(fpc.items())},'legacy_rows':len(old),'legacy_reconciliation':dict(c),'legacy_auto_to_supplement':dict(legacy_trans),'legacy_max_centi_KOI_encoding_error':str(maxres),'sqlite_parity':True,'certified_hunter_nulls':0,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False},indent=2,sort_keys=True))

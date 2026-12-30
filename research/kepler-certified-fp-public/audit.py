import pathlib,hashlib,collections as C,csv,json,gzip,math,sqlite3
P=pathlib.Path(__file__).parent;R=P.parent;plan=json.loads((P/'PLAN.json').read_text());get=lambda n:(R/n).read_bytes()
for n,h in plan['pins'].items():assert hashlib.sha256(get(n)).hexdigest()==h,n
assert b'not a valid table' in get('kepler-certified-fp-public/FPWG_RAW.csv');tables=list(csv.DictReader(get('kepler-certified-fp-public/TAP_SCHEMA.csv').decode().splitlines()))
assert len(tables)==46 and not any('fpwg' in str(x).lower() for x in tables)
raw=gzip.decompress(get('kepler-certified-fp-public/MAST_DR24_FP.csv.gz')).decode();records=list(csv.DictReader(raw.splitlines(),delimiter='|'));assert len(records)==599;cols=list(records[0]);assert not any('disp' in c.lower()for c in cols)
hosts=C.Counter(int(r['Kepler_Id'])for r in records);assert len(hosts)==592
by=C.defaultdict(list);tces=list(csv.DictReader(get('kepler-dr25-searched/TCE_ROWS.csv').decode().splitlines()));assert len(tces)==34032
for r in tces:
 k=int(r['kepid']);p=float(r['tce_period']);assert p>0;by[k].append(p)
lines=get('kepler-gaia-dr3-public/DR3.tsv').decode().splitlines();i=lines.index('KIC\tGaiaDR3\tTIC\tFlNSS');gaia=C.defaultdict(list)
for line in lines[i+3:]:
 if not line.strip():continue
 k,g,t,n=[x.strip()for x in line.split('\t')];gaia[int(k)].append((int(g),int(t)if t else None,int(n)))
assert sum(map(len,gaia.values()))==196762
c=C.Counter();comment=C.Counter();db=sqlite3.connect(':memory:');db.execute('CREATE TABLE event (id INTEGER PRIMARY KEY,kic INTEGER,p REAL)');db.execute('CREATE TABLE tce (kic INTEGER,p REAL)');db.executemany('INSERT INTO tce VALUES(?,?)',[(k,p)for k,v in by.items()for p in v]);db.execute('CREATE INDEX tk ON tce(kic)')
for j,r in enumerate(records):
 k=int(r['Kepler_Id']);p=float(r['period']);assert math.isfinite(p)and p>0;db.execute('INSERT INTO event VALUES(?,?,?)',(j,k,p));ps=by[k];direct=sum(abs(v/p-1)<=.01 for v in ps);harm=sum(any(abs(v/p-h)<=.01*h for h in (.5,2))for v in ps)
 tag='direct_unique'if direct==1 else'direct_multiple'if direct>1 else'harmonic_only'if harm else'no_orbit_match'if ps else'no_DR25_TCE';c[tag]+=1;comment[r['comment'].strip()]+=1
q=db.execute('SELECT CASE WHEN EXISTS(SELECT 1 FROM tce t WHERE t.kic=e.kic AND ABS(t.p/e.p-1)<=.01) THEN CASE WHEN (SELECT COUNT(*) FROM tce t WHERE t.kic=e.kic AND ABS(t.p/e.p-1)<=.01)=1 THEN "direct_unique" ELSE "direct_multiple" END WHEN EXISTS(SELECT 1 FROM tce t WHERE t.kic=e.kic AND (ABS(t.p/e.p-.5)<=.005 OR ABS(t.p/e.p-2)<=.02)) THEN "harmonic_only" WHEN EXISTS(SELECT 1 FROM tce t WHERE t.kic=e.kic) THEN "no_orbit_match" ELSE "no_DR25_TCE" END AS label,COUNT(*) FROM event e GROUP BY label').fetchall();assert dict(q)==dict(c)
alias=C.Counter()
for k in hosts:
 rr=gaia.get(k,[]);gs={r[0]for r in rr};ts={r[1]for r in rr if r[1] is not None};alias['DR3_mapped']+=bool(gs);alias['single_DR3']+=len(gs)==1;alias['single_TIC']+=len(ts)==1;alias['both_single']+=len(gs)==len(ts)==1;alias['NSS_flag']+=any(r[2]for r in rr)
print(json.dumps({'scope':plan['scope'],'observed_rows':len(records),'distinct_KIC':len(hosts),'column_count':len(cols),'all_update_dates':sorted({r['last_update_date']for r in records}),'explicit_FPWG_disposition_present':False,'legacy_comment_top10':comment.most_common(10),'DR25_period_relation':dict(c),'host_alias_counts':dict(alias),'distinct_hosts_with_DR25_TCE':sum(k in by and bool(by[k])for k in hosts),'sqlite_period_join_parity':True,'TAP_schema_tables':len(tables),'certified_nulls':0,'FAP':None,'FPP':None,'NFPP':None,'protected_access':False},indent=2,sort_keys=True))

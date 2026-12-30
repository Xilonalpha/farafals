"""Join existing actual fixed-A Hunter B-gate and morphology receipts, not calibration."""
import struct,json,hashlib,collections as C,pathlib,sqlite3
P=pathlib.Path(__file__).parent;R=P.parent
files={
 'terminal-gate-window-capture/ACTUAL_INPUT.bin':'9ac09672a84f50b8b683070ee7dfdf261d2401d072fdab04ace572b352a64992',
 'terminal-gate-window-capture/KOTLIN_PHASE_ONLY.tsv':'de2be27cd96f7bed2439cca05e0a10c3a74d337cf1631904bc787a4f74c3b7f2',
 'terminal-morphology-capture/ARCHIVED_RECEIPTS.final.jsonl':'5786d5ef9fb60bb7e37e911a9a440f06722c7773f2de7e4620acce099a2365ee'}
def pin(name):
 b=(R/name).read_bytes();assert hashlib.sha256(b).hexdigest()==files[name];return b
import io
f=io.BytesIO(pin(next(iter(files))))
def read(fmt):return struct.unpack('>'+fmt,f.read(struct.calcsize('>'+fmt)))
assert read('ii')==(0x47574231,28918)
data=f.read(28918*24);assert read('i')==(66,)
original=[];clocks=set()
for k in range(66):
 clk=f.read(32);assert clk[:24] not in clocks;clocks.add(clk[:24]);phases={}
 for phase in (0,25,50,75):
  p,n,h=read('iii');assert p==phase
  events=[read('qidd?') for _ in range(n)]
  assert sum(e[-1] for e in events)==h
  assert len({e[0] for e in events})==n
  phases[p]=(n,h)
 original.append(phases)
assert not f.read(1)
gate=C.defaultdict(dict)
for line in pin('terminal-gate-window-capture/KOTLIN_PHASE_ONLY.tsv').decode().splitlines():
 i,p,s,c,h,*more=line.split('\t');i,p,c,h=map(int,(i,p,c,h));assert s=='ACTUAL_GATE_OPERANDS_DIGEST' and p not in gate[i];assert (c,h)==original[i][p];gate[i][p]=(c,h)
assert len(gate)==66 and all(set(g)=={0,25,50,75} for g in gate.values())
morph=[json.loads(line) for line in pin('terminal-morphology-capture/ARCHIVED_RECEIPTS.final.jsonl').splitlines()]
assert len(morph)==78
# The fixed-archive replay procedures both load the identical first 66 fixed-A
# clocks and B rows in ordinal order, before the 12 additional morphology-only rows.
def d(v):return None if v is None else struct.unpack('>d',struct.pack('>q',int(v)))[0]
rows=[];counts=C.Counter()
for i,r in enumerate(morph[:66]):
 assert r['inputRows']==28918 and not r['calibrationEligible']
 a=gate[i];c={p:a[p][0] for p in a};h={p:a[p][1] for p in a}
 assert c[0]==r['odd']['eligibleEvents']+r['even']['eligibleEvents']
 assert c[50]==r['secondary']['eligibleEvents']
 sec=d(r['secondarySnrBits']);oe=d(r['oddEvenSigmaDiffBits']);veto=r['vetoPass']
 assert sec is not None
 assert veto==(oe is not None and 0<=oe<=3 and sec<3)
 alert=any(h[p]>0 for p in (25,50,75))
 rows.append(dict(i=i,covered=c[0],primary=h[0],half=h[50],quarter=h[25]+h[75],secondary=sec,odd_even=oe,morph_pass=veto,all_controls_covered=all(c[p]>=3 for p in (25,50,75)),alert=alert))
counts.update({
 'distinct_clocks':len(rows),'primary_and_morph_coverage_agree':len(rows),'secondary_and_half_gate_coverage_agree':len(rows),
 'half_control_hit':sum(r['half']>0 for r in rows),
 'half_control_hit_but_secondary_below_3':sum(r['half']>0 and r['secondary']<3 for r in rows),
 'half_control_hit_but_secondary_below_3_single_hit':sum(r['half']==1 and r['secondary']<3 for r in rows),
 'secondary_ge_3_without_half_control_hit':sum(r['half']==0 and r['secondary']>=3 for r in rows),
 'quarter_only_alert_and_secondary_below_3':sum(r['half']==0 and r['quarter']>0 and r['secondary']<3 for r in rows),
 'control_alert':sum(r['alert'] for r in rows),
 'control_alert_but_morph_pass':sum(r['alert'] and r['morph_pass'] for r in rows),
 'no_control_alert_but_morph_fail':sum(not r['alert'] and not r['morph_pass'] for r in rows),
 'all_primary_supported_ge_3':sum(r['covered']>=3 and r['covered']==r['primary'] for r in rows),
 'all_primary_supported_ge_3_but_control_alert':sum(r['covered']>=3 and r['covered']==r['primary'] and r['alert'] for r in rows),
 'odd_even_unestimable':sum(r['odd_even'] is None for r in rows),
 'odd_even_gt_3':sum(r['odd_even'] is not None and r['odd_even']>3 for r in rows),
 'secondary_ge_3':sum(r['secondary']>=3 for r in rows)})
db=sqlite3.connect(':memory:');db.execute('create table x(covered int,primaryHits int,half int,quarter int,secondary real,odd real,morph int,alert int)')
db.executemany('insert into x values(?,?,?,?,?,?,?,?)',[(r['covered'],r['primary'],r['half'],r['quarter'],r['secondary'],r['odd_even'],r['morph_pass'],r['alert']) for r in rows])
queries={'half_control_hit':'half>0','half_control_hit_but_secondary_below_3':'half>0 and secondary<3','half_control_hit_but_secondary_below_3_single_hit':'half=1 and secondary<3','secondary_ge_3_without_half_control_hit':'half=0 and secondary>=3','quarter_only_alert_and_secondary_below_3':'half=0 and quarter>0 and secondary<3','control_alert':'alert=1','control_alert_but_morph_pass':'alert=1 and morph=1','no_control_alert_but_morph_fail':'alert=0 and morph=0','all_primary_supported_ge_3':'covered>=3 and primaryHits=covered','all_primary_supported_ge_3_but_control_alert':'covered>=3 and primaryHits=covered and alert=1','odd_even_unestimable':'odd is null','odd_even_gt_3':'odd>3','secondary_ge_3':'secondary>=3'}
for k,q in queries.items():assert db.execute('select count(*) from x where '+q).fetchone()[0]==counts[k]
result=dict(input_pins=files,counts=dict(counts),scope='66 distinct fixed-A geometries sharing one public observational B-series; not 66 independent targets',morphology_only_rows_excluded=12,verified_gate_receipts=264,verified_clock_count_matches=132,independent_sqlite_counts=len(queries),fap=None,fpp=None,nfpp=None,protected_access=False,threshold_change=False)
(P/'RESULT.json').write_text(json.dumps(result,indent=2,sort_keys=True)+'\n')
print(json.dumps(result,indent=2,sort_keys=True))

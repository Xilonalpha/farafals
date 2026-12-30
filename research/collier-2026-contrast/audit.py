"""Audit published 2026 Collier et al. tabular results; no protected data."""
from lxml import html
from decimal import Decimal as D
import hashlib,json,re,pathlib,statistics,sqlite3,math
P=pathlib.Path(__file__).parent
b=(P/'PAPER.html').read_bytes()
assert hashlib.sha256(b).hexdigest()=='1e70d57b9f8496acf5cc80d7b089f3caa47dd6faf0fb04f226eafb5c6ccceb20'
s=html.fromstring(b)
def val(c):
 return (c.xpath('.//*[local-name()="math"]/@alttext') or [c.text_content().strip()])[0]
def prob(v):
 if v==r'\cdots':return None
 a,e=re.fullmatch(r'([\d.]+)\\times 10\^\{(-?\d+)\}',v).groups()
 return D(a)*D(10)**int(e)
def rows(tid):
 return [r.xpath('./td|./th') for r in s.xpath(f'//table[@id="{tid}"]//tr')[1:]]
pairs=[]
for c in rows('S5.T3.4'):
 pairs.append(dict(name=val(c[0]),fpp=prob(val(c[7])),no_cc=prob(val(c[8])),rp=D(val(c[3]).split('^')[0]),group='new'))
known={}
for c in rows('S5.T4.2'):
 p=dict(name=val(c[0]),fpp=prob(val(c[3])),no_cc=prob(val(c[4])),rp=None,group='previous')
 pairs.append(p);known[p['name']]=val(c[5])
curves={val(c[0]):(D(val(c[4])),D(val(c[5])),val(c[6])) for c in rows('S3.T2.8')}
assert len(pairs)==80 and len({p['name'] for p in pairs})==80 and len(curves)==53
paired=[p for p in pairs if p['no_cc'] is not None];assert len(paired)==68
flags={**{n:v[2] for n,v in curves.items()},**known}
assert all(flags[p['name']] in ('Y','N') for p in paired)
threshold=D('0.015')
# Borderline rounded values are adjudicated only by the paper's separate table flag.
assert all((p['no_cc']>threshold)==(flags[p['name']]=='Y') for p in paired if p['no_cc']!=threshold)
assert all(p['fpp']>0 and p['no_cc']>p['fpp'] for p in paired)
g={}
for lo,hi in [(D(0),D('1.7')),(D('1.7'),D(4)),(D(4),D(99))]:
 z=[p for p in paired if p['rp'] is not None and lo<=p['rp']<hi]
 g[f'{lo}-{hi}']={'paired':len(z),'published_cc_dependent':sum(flags[p['name']]=='Y' for p in z)}
# Idealized equal-throughput total eclipse, two-source model, same photometric band.
# Not a certification of PRF/contamination, because contrast varies with band and position.
limits={}
db=sqlite3.connect(':memory:')
db.execute('create table curves(c05 real,c10 real)')
db.executemany('insert into curves values (?,?)',[(float(a),float(b)) for a,b,_ in curves.values()])
for ppm in [50,80,120,300,800,1000,3000,10000]:
 d=ppm*1e-6;req=-2.5*math.log10(d/(1-d))
 n05=sum(float(a)>=req for a,_,_ in curves.values())
 n10=sum(float(b)>=req for _,b,_ in curves.values())
 assert (n05,n10)==db.execute('select sum(c05>=?),sum(c10>=?) from curves',(req,req)).fetchone()
 limits[str(ppm)]={'required_delta_mag':req,'curves_at_0.5_arcsec':n05,'curves_at_1_arcsec':n10}
db.execute('create table results(fpp real,no_cc real,flag text)')
db.executemany('insert into results values(?,?,?)',[(float(p['fpp']),float(p['no_cc']),flags[p['name']]) for p in paired])
assert (68,49,49,1,68)==db.execute("select count(*),sum(flag='Y'),sum(no_cc>0.015),sum(no_cc=0.015),sum(no_cc>fpp) from results").fetchone()
result=dict(source='https://doi.org/10.3847/1538-3881/aea4aa',preprint='https://arxiv.org/html/2608.21560v2',
 source_sha256=hashlib.sha256(b).hexdigest(),validated_rows=80,paired_rows=68,unpaired_rows=12,
 published_cc_dependent=sum(flags[p['name']]=='Y' for p in paired),rounded_strict_above=sum(p['no_cc']>threshold for p in paired),rounded_equal=sum(p['no_cc']==threshold for p in paired),
 all_68_increase=True,median_fpp_ratio=float(statistics.median(p['no_cc']/p['fpp'] for p in paired)),
 new_planet_radius_bins=g,contrast_curve_rows=len(curves),ideal_same_band_equal_throughput_limits=limits,
 scenario_table='HTML appendix provides schema only; no per-scenario probabilities are inferred',fap=None,fpp=None,nfpp=None,
 caveat='External model probabilities on selected validated candidates; no Hunter calibration or null labels. Contrast limits in native bands, not universal TESS limits. No protected data read. No production changes.')
(P/'RESULT.json').write_text(json.dumps(result,indent=2,sort_keys=True)+'\n')
print(json.dumps(result,indent=2,sort_keys=True))

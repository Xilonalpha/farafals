from pathlib import Path
import json,re,sys
d=Path(__file__).resolve().parent
repo=d.parents[1]/'app/src/main/java/com/synthesis/data/repository/exoplanet'
rows=json.loads((d/'catalog.json').read_text())
t,=json.loads((d/'toi.json').read_text())
assert t['tfopwg_disp']=='PC'
rows.append(dict(pl_name='TOI-'+t['toi'],tic_id='TIC '+str(t['tid']),pl_orbper=t['pl_orbper']))
p=repo/'ExoplanetCatalogRepository.kt'
s=p.read_text()
assert len(rows)==8
for r in rows:
 m=re.search(r'toiId = "'+re.escape(r['pl_name'])+r'(?: \(Benchmark\))?",\s*ticId = "([^"]+)",\s*disposition = TfopwgDisposition.(\w+),\s*catalogSource = [^,]+,\s*orbitalPeriodDays = ([^,]+),[^\n]*',s)
 assert m and m[1]==r['tic_id'] and m[2]==('PC' if r is rows[-1] else 'CONFIRMED'),r
 val=json.dumps(r['pl_orbper'])
 if '--apply' in sys.argv:
  s=s[:m.start(3)]+val+', // NASA '+('toi' if r is rows[-1] else 'pscomppars')+' 2026-12-18'+s[m.end():]
 else: assert m[3]==val,r
if '--apply' in sys.argv:
 p.write_text(s.replace('(~630 ani perioadă orbitală; nu tranzitează)','(perioadă indisponibilă în pscomppars)'))
 for name in ['AdvancedDiscoveryRepository','UnvettedHuntRepository']:
  p=repo/(name+'.kt')
  p.write_text(p.read_text().replace('periodDays = 27.8098,','periodDays = 27.810124,').replace('periodDays = 748.07,','periodDays = 748.0739416,'))
print('PASS 8 catalog IDs, dispositions and periods including missing HIP period')

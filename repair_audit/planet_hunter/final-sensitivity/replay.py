"""Frozen, real MAST regression; no network catalogue timing is passed to the fit."""
import argparse, csv, concurrent.futures, hashlib, subprocess, runpy
from pathlib import Path
HERE=Path(__file__).resolve().parent
E=Path('app/src/main/java/com/synthesis/engine/xilon')
p=argparse.ArgumentParser(description=__doc__);p.add_argument('out',type=Path);p.add_argument('--kotlinc',default='kotlinc');p.add_argument('--full',action='store_true'); a=p.parse_args();out=a.out.resolve();data=out/'data';data.mkdir(parents=True,exist_ok=True)
rows=list(csv.DictReader((HERE/'panel.tsv').open(),delimiter='\t'))
if not a.full: rows=[r for r in rows if r['tic'] in {'261136679','46432937','20072363','29706981'}]
manifest=out/'panel.tsv'
with manifest.open('w') as f:
 w=csv.DictWriter(f,fieldnames=list(rows[0]),delimiter='\t',lineterminator='\n');w.writeheader();w.writerows(rows)
def fetch(r):
 name=r['file'];assert Path(name).name==name and name.endswith('-s_lc.fits')
 digits=r['tic'].zfill(16); assert len(digits)==16 and digits.isdigit()
 uri=f'https://archive.stsci.edu/missions/tess/tid/s{int(r["sector"]):04d}/'+'/'.join(digits[i:i+4] for i in range(0,16,4))+'/'+name
 f=data/name
 if not f.exists():
  tmp=f.with_suffix('.part');subprocess.run(['curl','-fsSL','--proto','=https','--proto-redir','=https','--max-time','90','--retry','2',uri,'-o',str(tmp)],check=True)
  assert hashlib.sha256(tmp.read_bytes()).hexdigest()==r['sha256'];tmp.replace(f)
 assert hashlib.sha256(f.read_bytes()).hexdigest()==r['sha256'],name
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:list(pool.map(fetch,rows))
source=runpy.run_path(str(HERE.parent/'replay-unpromoted.py'))['source'];(out/'Engine.kt').write_text(source())
subprocess.run([a.kotlinc,'-include-runtime','-d',str(out/'replay.jar'),str(out/'Engine.kt'),str(HERE/'CorrectedReplay.kt'),*map(str,[E/f'{n}.kt' for n in ('PlanetHunterPolicy','TransitShape','HunterResiduals','HunterTceMatch')])],check=True)
result=subprocess.check_output(['java','-Xmx1000m','-jar',str(out/'replay.jar'),str(data),str(manifest)],text=True);(out/'corrected.tsv').write_text(result)
res=list(csv.DictReader(result.splitlines(),delimiter='\t'));assert len(res)==len(rows)//2*5 and all(r['arm']!='ERROR' for r in res)
std={r['tic']:r for r in res if r['arm']=='STANDARD'}
assert abs(float(std['261136679']['fitP'])-6.267823)<0.01*6.267823 and std['261136679']['Bsupport']=='4' and std['261136679']['Bcovered']=='4' and std['261136679']['Bcontrol']=='0' and std['261136679']['A_gate']=='false'
assert 30000<float(std['46432937']['depth'])<1e6 and std['46432937']['numerical_pass']=='true' and std['46432937']['Bsupport']=='14' and std['46432937']['Bcovered']=='14'
assert all(r['numerical_pass']=='false' for r in res if r['tic'] in ('20072363','29706981'))
print('Pinned real-FITS regression: Pi Men period and B repeat restored (not promoted); deep known planet passes numerical gates; no EB control passes.')

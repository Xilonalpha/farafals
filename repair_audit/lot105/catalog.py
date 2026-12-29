from pathlib import Path
import re,subprocess,time
import tempfile
folder=Path(tempfile.mkdtemp())
folder.mkdir(exist_ok=True)
ids=set()
for k in range(1,47):
 f=folder/str(k)
 if not f.exists():
  time.sleep(.45)
  r=subprocess.run(['curl','-fsSL','-m','10','https://tessebs.villanova.edu/?order_by=tic&page='+str(k),'-o',str(f)])
  if r.returncode:raise ValueError(k)
 data=f.read_text()
 hits=re.findall(r'href="(\d{10})"',data)
 if not hits or set(hits)&ids:raise ValueError(k)
 ids.update(hits)
 print(k,len(ids),flush=True)
Path('targets-refresh.txt').write_text(''.join(str(int(x))+'\n' for x in sorted(ids)))

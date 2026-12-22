import concurrent.futures,hashlib,re,subprocess,pathlib,csv,sys
repo=pathlib.Path(sys.argv[1]);root=pathlib.Path(sys.argv[2]);index=root/'indices';index.mkdir(exist_ok=True)
pairs=[(54,55),(76,77),(89,90)]
pattern=re.compile(rb'tess\d{13}-s(\d{4})-(\d{16})-\d{4}-s_lc\.fits')
excluded=set()
# Extract prior named SPOC files and TIC metadata from audit tree; conservative.
files=subprocess.check_output(['git','-C',str(repo),'ls-tree','-r','--name-only','HEAD','repair_audit'],text=True).splitlines()
for name in files:
 p=repo/name
 if not p.is_file() or p.stat().st_size>100_000_000: continue
 try:b=p.read_bytes()
 except OSError:continue
 excluded.update(int(m.group(2)) for m in pattern.finditer(b))
def sha(b):return hashlib.sha256(b).hexdigest()
def get(s):
 url=f'https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_{s}_lc.sh'
 f=index/f'{s}.sh'
 if not f.exists():subprocess.run(['curl','-fsSL','--max-time','60','--retry','2',url,'-o',str(f)],check=True)
 b=f.read_bytes();m={}
 for match in pattern.finditer(b):
  sid,tic=map(int,match.groups())
  if sid==s and tic not in excluded:
   name=match[0].decode()
   m[tic]=min(name,m.get(tic,name))
 return s,(m,sha(b))
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool: indexes=dict(pool.map(get,[s for pair in pairs for s in pair]))
output=[]
for a,b in pairs:
 ma,ha=indexes[a];mb,hb=indexes[b];ix=set(ma)&set(mb)-excluded
 t=min(ix,key=lambda t:sha(f'SINTESYS-FAP-ORBIT-NEGATIVE-CONTROL-20261222-v1:{a}/{b}:{t}'.encode()))
 excluded.add(t)
 output.append([t,a,b,ma[t],mb[t],ha,hb,len(ix),'UNADJUDICATED_ENGINEERING_CONTROL'])
with (root/'evidence'/'roster.tsv').open('w') as f:
 w=csv.writer(f,delimiter='\t',lineterminator='\n');w.writerow(['tic','sectorA','sectorB','fileA','fileB','indexShaA','indexShaB','eligibleIntersection','label']);w.writerows(output)
print((root/'evidence'/'roster.tsv').read_text())
print('roster_sha256',sha((root/'evidence'/'roster.tsv').read_bytes()))

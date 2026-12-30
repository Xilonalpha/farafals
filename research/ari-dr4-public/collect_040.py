import json,hashlib,collections,re,pathlib,urllib.request,concurrent.futures,sys,os
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest();src=P/'../public-sector-gaia-source/PUBLIC_S99_S100_NOMINAL_GAIA_MAP.json';b=src.read_bytes();assert H(b)=='8d45d30140f710f7b1d992b110e88859c95a7b56ca6c2bca6fe9e9e9d46683b0';x=json.loads(b);assert len(x)==5578;ids={int(z)for r in x for z in r['dr3']};assert len(ids)==5515
kinds={'Dr3Neighbourhood':'Cross_match','VariEclipsingBinary':'Variability'};meta={}
for k in kinds:
 size={p:int(n)for p,n in (l.rstrip().split('\t')for l in (P/(k+'_data_file_sizes.txt')).open())};md5={p:h for h,p in (l.split()for l in (P/(k+'_MD5SUM.txt')).open())};assert size.keys()==md5.keys() and len(size)==1788
 meta[k]={re.search(r'region=([0-9A-B]+)',p).group(1):(p,size[p],md5[p])for p in size};assert len(meta[k])==1788
assert meta['Dr3Neighbourhood'].keys()==meta['VariEclipsingBinary'].keys();counts=collections.Counter();mapping={}
for i in ids:
 hp=i>>35;top=hp>>24; ds='0123456789AB'[top]+''.join(str((hp>>s)&3)for s in range(22,-1,-2));m=[p for p in meta['Dr3Neighbourhood'] if ds.startswith(p)];assert len(m)==1;mapping[i]=m[0];counts[m[0]]+=1
regions=sorted(counts,key=lambda p:(-counts[p],p))[:40];tasks=[(k,r,*meta[k][r])for r in regions for k in kinds];assert len(tasks)==80 and sum(t[3]for t in tasks)<700_000_000
plan={'public_aliases':len(ids),'regions_in_frame':len(counts),'selected_regions':regions,'public_aliases_nominal_region':sum(counts[r]for r in regions),'total_planned_bytes':sum(t[3]for t in tasks),'all_nominal_regions_dr3_neighbourhood_bytes':sum(meta['Dr3Neighbourhood'][r][1] for r in counts),'all_nominal_regions_eb_bytes':sum(meta['VariEclipsingBinary'][r][1] for r in counts),'files':[{'kind':k,'region':r,'relative_path':p,'bytes':n,'md5':md} for k,r,p,n,md in tasks]}
(P/'FROZEN_PUBLIC_TILE_PLAN_040.json').write_text(json.dumps(plan,sort_keys=True,indent=2)+'\n');print({k:v for k,v in plan.items()if k!='files'},flush=True)
import shutil
new_bytes=sum(t[3] for t in tasks if not (P/pathlib.Path(t[2]).name).is_file())
assert shutil.disk_usage(P).free-new_bytes>1_400_000_000, ('insufficient remaining disk',new_bytes,shutil.disk_usage(P).free)
def get(task):
 k,r,path,n,md=task;url='https://cdn.gea.esac.esa.int/Gaia/gdr4/'+kinds[k]+'/'+k+'/'+path.removeprefix('./');dest=P/pathlib.Path(path).name
 if dest.is_file():data=dest.read_bytes()
 else:
  with urllib.request.urlopen(url,timeout=50) as z:data=z.read(n+1);assert z.status==200
  assert len(data)==n and hashlib.md5(data).hexdigest()==md
  tmp=dest.with_suffix('.partial');tmp.write_bytes(data);os.replace(tmp,dest)
 assert len(data)==n and hashlib.md5(data).hexdigest()==md
 print(k,r,n,H(data),flush=True);return {'kind':k,'region':r,'file':dest.name,'bytes':n,'md5':md,'sha256':H(data)}
from concurrent.futures import ThreadPoolExecutor
rec=[];receipt_dir=P/'receipts_040';receipt_dir.mkdir(exist_ok=True)
from itertools import islice
with ThreadPoolExecutor(max_workers=2) as ex:
 for off in range(0,len(tasks),2):
  futures=[ex.submit(get,t) for t in tasks[off:off+2]]
  for fut in futures:
   result=fut.result();rec.append(result)
   dst=receipt_dir/(result['file']+'.json');tmp=dst.with_suffix('.tmp')
   tmp.write_text(json.dumps(result,sort_keys=True,indent=2)+'\n');os.replace(tmp,dst)
(P/'RECEIPTS_040.json').write_text(json.dumps(rec,sort_keys=True,indent=2)+'\n')

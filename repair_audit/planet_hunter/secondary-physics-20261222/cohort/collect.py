import concurrent.futures,csv,hashlib,io,json,re,subprocess,urllib.parse
from pathlib import Path
p=Path(__file__).parent
def get(u,f):
 if not f.exists():
  temp=f.with_suffix(f.suffix+'.part');subprocess.run(['curl','-fsSL','--proto','=https','--proto-redir','=https','--max-time','90','--retry','2',u,'-o',str(temp)],check=True);temp.replace(f)
 return f
q="select pl_name,tic_id,pl_orbper,pl_trandep,pl_rade,pl_eqt,discoverymethod from pscomppars where tran_flag=1 and tic_id is not null and pl_orbper>0.20 and pl_orbper<8 and pl_trandep is not null and pl_rade is not null and pl_eqt is not null order by tic_id asc"
allq='select distinct tic_id from pscomppars where tic_id is not null order by tic_id asc'
urls=[('all-planet-tic.json','https://exoplanetarchive.ipac.caltech.edu/TAP/sync?'+urllib.parse.urlencode({'query':allq,'format':'json'})),('nasa.json','https://exoplanetarchive.ipac.caltech.edu/TAP/sync?'+urllib.parse.urlencode({'query':q,'format':'json'})),('eb.csv','https://archive.stsci.edu/hlsps/tess-ebs/hlsp_tess-ebs_tess_lcf-ffi_s0001-s0026_tess_v1.0_cat.csv')]+[(f'sector{s}.sh',f'https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_{s}_lc.sh') for s in range(1,27)]
with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool:list(pool.map(lambda x:get(x[1],p/'inputs'/x[0]),urls))
idx={}
for s in range(1,27):
 x=(p/'inputs'/f'sector{s}.sh').read_text()
 d={}
 for name in re.findall(r'tess\d+-s\d{4}-\d{16}-\d{4}-s_lc\.fits',x):
  tic=int(name.split('-')[2]);d[tic]=name
 idx[s]=d
 print(s,len(d))
print('NASA',len(json.loads((p/'inputs/nasa.json').read_text())))
print('EB header',list(csv.DictReader((p/'inputs/eb.csv').open()))[0])

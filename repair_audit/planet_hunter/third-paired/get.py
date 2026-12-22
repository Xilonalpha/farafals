import concurrent.futures,csv,hashlib,io,json,re,subprocess,urllib.parse
from pathlib import Path
p=Path(__file__).parent
def get(u,f):
 if not f.exists():
  temp=f.with_suffix(f.suffix+'.part');subprocess.run(['curl','-fsSL','--proto','=https','--proto-redir','=https','--max-time','90','--retry','2',u,'-o',str(temp)],check=True);temp.replace(f)
 return f
q="select pl_name,tic_id,pl_orbper,pl_trandep,discoverymethod from pscomppars where tran_flag=1 and tic_id is not null and pl_orbper>0.20 and pl_orbper<8 and pl_trandep is not null order by tic_id asc"
allq='select distinct tic_id from pscomppars where tic_id is not null order by tic_id asc'
urls=[('all-planet-tic.json','https://exoplanetarchive.ipac.caltech.edu/TAP/sync?'+urllib.parse.urlencode({'query':allq,'format':'json'})),('nasa.json','https://exoplanetarchive.ipac.caltech.edu/TAP/sync?'+urllib.parse.urlencode({'query':q,'format':'json'})),('eb.csv','https://archive.stsci.edu/hlsps/tess-ebs/hlsp_tess-ebs_tess_lcf-ffi_s0001-s0026_tess_v1.0_cat.csv')]+[(f'sector{s}.sh',f'https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_{s}_lc.sh') for s in range(1,27)]
with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool:list(pool.map(lambda x:get(x[1],p/'inputs'/x[0]),urls))

import csv, subprocess, concurrent.futures, pathlib
rows=list(csv.DictReader(open('frozen.tsv'),delimiter='\t'))
def getcoord(p):
 with open(p,'rb') as f:
  vals={}
  for i in range(1000):
   x=f.read(80).decode('ascii'); k=x[:8].strip()
   if k=='END':break
   if k in ('RA_OBJ','DEC_OBJ'):vals[k]=float(x[10:].split('/')[0].strip())
 return vals['RA_OBJ'],vals['DEC_OBJ']
def go(job):
 row,count=job;ra,dec=getcoord('fits/'+row['fileA']);radius=(.1/3.141592653589793)**.5
 cols='COUNT(*) AS n' if count else 'phot_g_mean_mag, phot_bp_mean_mag, phot_rp_mean_mag, parallax, parallax_over_error'
 adql=f"SELECT {cols} FROM gaiadr3.gaia_source WHERE 1=CONTAINS(POINT('ICRS',ra,dec),CIRCLE('ICRS',{ra},{dec},{radius})) AND phot_g_mean_mag < 21"
 endpoint='https://gea.esac.esa.int/tap-server/tap/sync';name=('gaia-count-' if count else 'gaia-')+row['tic']+'.csv'; proc=subprocess.run(['curl','-fLsS','--connect-timeout','8','--max-time','40','-G',endpoint,'--data-urlencode','REQUEST=doQuery','--data-urlencode','LANG=ADQL','--data-urlencode','FORMAT=csv','--data-urlencode','QUERY='+adql,'-o',name],capture_output=True,text=True)
 if proc.returncode:return [row['tic'],str(ra),str(dec),str(count),str(proc.returncode),proc.stderr.strip()]
 try:
  tbl=list(csv.DictReader(open(name))); assert len(tbl)>0 and ('n' if count else 'phot_g_mean_mag') in tbl[0];return [row['tic'],str(ra),str(dec),str(count),'OK',str(tbl[0]['n'] if count else len(tbl))]
 except Exception as e:return [row['tic'],str(ra),str(dec),str(count),'PARSE',repr(e)]
with concurrent.futures.ThreadPoolExecutor(8) as ex:
 for x in ex.map(go,[(r,c) for r in rows for c in (False,True)]):print('\t'.join(x),flush=True)

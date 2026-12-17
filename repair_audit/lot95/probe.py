import subprocess,json,concurrent.futures,urllib.parse,pathlib,hashlib
ids='142087638,159159904,110996418,192790476,260128333,103633434,166184428,27491137,307958020'
def nasa(q):return 'https://exoplanetarchive.ipac.caltech.edu/TAP/sync?'+urllib.parse.urlencode(dict(query=q,format='json'))
def tap(host,q): return 'https://'+host+'/sync?'+urllib.parse.urlencode(dict(REQUEST='doQuery',LANG='ADQL',FORMAT='json',QUERY=q))
v='tapvizier.cds.unistra.fr/TAPVizieR/tap'
u={'toi':nasa('select tid,toi,ra,dec,pl_orbper,tfopwg_disp from toi where tid in ('+ids+') or toi in (2404.01,5171.01,2459.01,1338.01,1235.01,4336.01,2076.01,4633.01)'),
'ps':nasa("select pl_name,tic_id,ra,dec,pl_orbper from pscomppars where hostname in ('TOI-1338','TOI-1235','TOI-2076','TOI-4633','TOI-4336 A','TOI-2459','HD 115587')"),
'control':nasa('select top 1 pl_name from ps'),
'mast':'https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/150428135/tces/',
'viz':tap(v,'SELECT TOP 1 TIC, RAJ2000, DEJ2000, Tmag, Teff, Rad, Mass, d, Lum FROM "IV/39/tic82" WHERE TIC = 150428135'),
'pht':tap(v,'SELECT TOP 200 TIC, Per, Dur, Depth, Rp FROM "J/MNRAS/501/4669/table1" ORDER BY TIC ASC'),
'simbad':tap('simbad.cds.unistra.fr/simbad/sim-tap',"SELECT TOP 1 basic.main_id, basic.otype_txt FROM basic JOIN ident ON basic.oid = ident.oidref WHERE ident.id = 'TIC 150428135'"),
'gaia':tap('gea.esac.esa.int/tap-server/tap','SELECT TOP 1 source_id,ra,dec FROM gaiadr3.gaia_source'),
'ctoi':'https://exofop.ipac.caltech.edu/tess/download_ctoi.php?sort=ctoi&output=csv'}
def get(k):
 a=subprocess.run(['curl','-LsS','-m','30','-w','\n%{http_code}',u[k]],capture_output=True)
 b,_,code=a.stdout.rpartition(b'\n')
 print(k,code,len(b),b[:110],flush=True)
 x=dict(url=u[k],status=code.decode(),bytes=len(b),sha256=hashlib.sha256(b).hexdigest(),error=a.stderr.decode()[:150])
 try:
  d=json.loads(b);x['sample']=d[:50] if isinstance(d,list) else {j:v[:5] if isinstance(v,list) else v for j,v in d.items()}
 except Exception:x['prefix']=b[:350].decode(errors='replace')
 pathlib.Path('rerun').mkdir(exist_ok=True)
 pathlib.Path('rerun',k+'.json').write_text(json.dumps(x,indent=2))
if __name__=='__main__':
 with concurrent.futures.ThreadPoolExecutor(5) as pool:list(pool.map(get,u))

import subprocess
from follow import *
import urllib.parse
def tap(q):
 url='https://gea.esac.esa.int/tap-server/tap/sync?'+urllib.parse.urlencode(dict(REQUEST='doQuery',LANG='ADQL',FORMAT='json',QUERY=q))
 z=json.loads(subprocess.check_output(['curl','-fsSL','--max-time','35',url]))
 assert isinstance(z['data'],list)
 return dict(query=q,columns=[r['name'] for r in z['metadata']],rows=z['data'])
q="SELECT TOP 100 source_id,ra,dec,phot_g_mean_mag,phot_variable_flag,ruwe FROM gaiadr3.gaia_source WHERE 1=CONTAINS(POINT('ICRS',ra,dec),CIRCLE('ICRS',78.94227954,-64.22649860,0.0116666667))"
r=tap(q)
Path('gaia.json').write_text(json.dumps(r,indent=2))
print(len(r['rows']),r['rows'][:2],flush=True)
ids=','.join(str(z[0]) for z in r['rows'] if z[4]=='VARIABLE')
if ids:
 c=tap('SELECT source_id,best_class_name,best_class_score FROM gaiadr3.vari_classifier_result WHERE source_id IN ('+ids+')')
 Path('classes.json').write_text(json.dumps(c,indent=2))
 print(c['rows'])
for z in c['rows'] if ids else []:
 if z[1]=='RR':
  rr=tap('SELECT source_id,pf,p1_o FROM gaiadr3.vari_rrlyrae WHERE source_id='+str(z[0]))
  print(rr)
  Path('rr.json').write_text(json.dumps(rr,indent=2))

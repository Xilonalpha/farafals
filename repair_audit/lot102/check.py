from pathlib import Path
import math,json,re,runpy
root=Path(__file__).resolve().parent
src=root.parents[1]/'app/src/main'
for i in ('141913165','167418703'):
 data=json.loads((root/(i+'.json')).read_text())
 assert data['basic_info']['tic_id']==i
 s=next(src.rglob('Tic'+i+'Report.kt')).read_text()
 star=data['stellar_parameters'][1]
 mag=next(x for x in data['magnitudes'] if x['band']=='TESS')
 for name,v,tol in [('tessMag',mag['value'],.0005),('starTeffKelvin',star['teff'],.01),('starMassSolar',star['mass'],.001),('starRadiusSolar',star['srad'],.0005)]:
  assert abs(float(re.search(name+r': Double\?? = ([.0-9]+)',s)[1])-float(v))<=tol
 c=data['coordinates']
 a,d=map(math.radians,map(float,[c['ra'],c['dec']]))
 u=[math.cos(a)*math.cos(d),math.sin(a)*math.cos(d),math.sin(d)]
 x,y,z=[sum(t*w for t,w in zip(u,row)) for row in [(-.0548755604,-.8734370902,-.4838350155),(.4941094279,-.4448296300,.7469822445),(-.8676661490,-.1980763734,.4559837762)]]
 assert abs(math.degrees(math.atan2(y,x))%360-float(c['galactic_long']))<.0002
 assert abs(math.degrees(math.asin(z))-float(c['galactic_lat']))<.0002
 print(i,'stellar and galactic OK')
runpy.run_path(str(root/'transit.py'))

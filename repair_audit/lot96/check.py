from pathlib import Path
import gzip,json,statistics,math
base=Path(__file__).resolve().parents[1]/'lot95'
read=lambda f:json.loads((base/(f+'.json')).read_text())['sample']
r=json.load(gzip.open(base/'mast-table.json.gz'))['data']
h=read('info')['DV Data Header']
assert h['TICID']==150428135 and h['SIMDATA']=='0'
rows=[(o['PHASE']/h['TPERIOD'],o['LC_DETREND'],o['MODEL_INIT']) for o in r if all(x!=None and math.isfinite(x) for x in (o['PHASE'],o['LC_DETREND'],o['MODEL_INIT']))]
w=h['TDUR']/(48*h['TPERIOD'])
out=[o for o in rows if abs(o[0])>1.4*w and abs(abs(o[0])-.5)>.8*w]
core=[o for o in rows if abs(o[0])<=.6*w]
mean=statistics.mean
for k in (1,2):
 depth=(mean(o[k] for o in out)-mean(o[k] for o in core))*1e6
 print('core ppm',k,depth)
peak=-min(o[2] for o in rows)*1e6
assert abs(peak-h['TDEPTH'])<1
x=mean(o[2] for o in rows);y=mean(o[1] for o in rows)
scale=sum((a-x)*(b-y) for _,b,a in rows)/sum((a-x)**2 for _,b,a in rows)
print('paired rows, peak ppm, OLS scale, fitted ppm',len(rows),peak,scale,peak*scale)
for o in read('details'):
 p=o['pl_orbper'];d=o['pl_trandurh'];f=d/(24*p)
 assert 0<f<1 and math.isclose(f*24*p,d)
 if f<.002:print(o['toi'],'old hours',.002*24*p,'actual',d)
assert abs(peak*scale-3310.105)<.01
assert len(core)>=3 and len(out)>=5

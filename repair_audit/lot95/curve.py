from probe import *
import statistics,math
def load(k):
 if k=='table' and pathlib.Path('mast-table.json.gz').exists():
  import gzip
  b=gzip.decompress(pathlib.Path('mast-table.json.gz').read_bytes())
  assert hashlib.sha256(b).hexdigest()==json.load(open('table.json'))['sha256']
  return json.loads(b)
 if k=='info':return json.load(open('info.json'))['sample']
 x=json.load(open(k+'.json'));b=subprocess.check_output(['curl','-fsSL','-m','45',x['url']])
 assert hashlib.sha256(b).hexdigest()==x['sha256'], "Changed response: re-audit"
 if k=='table':
  import gzip
  pathlib.Path('mast-table.json.gz').write_bytes(gzip.compress(b,mtime=0))
 return json.loads(b)
t=load('table')
h=load('info')['DV Data Header']
assert h['TICID']==150428135 and h['SECTORS']=='s0001-s0003' and h['EXTNAME']=='TCE_1'
r=t['data'];p=[a['PHASE'] for a in r];d=statistics.median(y-x for x,y in zip(p,p[1:]))
a=[o for o in r if o['LC_DETREND'] is not None and math.isfinite(o['LC_DETREND'])]
inside=[o['LC_DETREND'] for o in a if abs(o['PHASE'])*24<h['TDUR']/2]
out=[o['LC_DETREND'] for o in a if abs(o['PHASE'])*24>h['TDUR']]
core=[o["LC_DETREND"] for o in a if abs(o["PHASE"])*24<=h["TDUR"]*0.3]
baseline=[o["LC_DETREND"] for o in a if abs(o["PHASE"])*24>h["TDUR"]*0.7]
print("core ppm",1e6*(statistics.mean(baseline)-statistics.mean(core)),"SNR",(statistics.mean(baseline)-statistics.mean(inside))/(statistics.stdev(baseline)*math.sqrt(1/len(baseline)+1/len(inside))))
print(len(r),len(a),min(p),max(p),d,h['TIMEDEL'],len(inside),len(out),1e6*(statistics.mean(out)-statistics.mean(inside)),h['TDEPTH'])

assert len(a)==31555 and len(r)==58263 and abs(d-h['TIMEDEL'])<1e-7
assert h['SIMDATA']=='0' and h['TIMEUNIT']=='d'
assert 2901<1e6*(statistics.mean(baseline)-statistics.mean(core))<2902
assert 15.49<(statistics.mean(baseline)-statistics.mean(inside))/(statistics.stdev(baseline)*math.sqrt(1/len(baseline)+1/len(inside)))<15.50

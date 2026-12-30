"""Conservative conditional geometry for all public TCE rows, not a gate or FAP."""
import ast,collections,csv,decimal,hashlib,json,math,pathlib,re
import numpy as np
from scipy.integrate import quad
P=pathlib.Path(__file__).parent;R=P.parent; H=lambda b:hashlib.sha256(b).hexdigest();D=decimal.Decimal
src=(R/'audit.py').read_bytes()
tree=ast.parse(src)
pinsnode=next(x for x in tree.body if isinstance(x,ast.Assign)and any(isinstance(t,ast.Name)and t.id=='pins'for t in x.targets))
pins=ast.literal_eval(pinsnode.value)
p=R;read=lambda f:(p/f).read_bytes()
def read(f):
 b=(R/f).read_bytes();assert H(b)==pins[f],f;return b
node=next(x for x in tree.body if isinstance(x,ast.FunctionDef)and x.name=='table');exec(compile(ast.Module(body=[node],type_ignores=[]),'exact_MRT_parser','exec'),globals())
rows=table('table2.txt');bys={r['TIC']:r for r in rows};assert len(bys)==221
def f(x,k):return float(x[k])
def bounds(e,i,a,rs):
 # projected sky separation squared r²(cos²i + sin²i cos²u).
 # r >= a(1-e), and an eclipse requires separation <= r1+r2.
 # For any u, |cos u| <= sqrt(q²-cos²i)/sin i (conditional).
 q=rs/(a*(1-e));ci=abs(math.cos(math.radians(i)));si=abs(math.sin(math.radians(i)))
 if q<ci:return None
 d=math.asin(min(1.,math.sqrt(max(0.,q*q-ci*ci))/si)) if si>0 else math.pi/2
 # normalized dt/df peaks at apastron, so any arc of width 2d
 # is at most integral over apastron-centered arc; max time offset
 # between a conjunction and a point within its angle window <=
 # integral over apastron-centered arc of length d.
 density=lambda x: (1-e*e)**1.5/(2*math.pi*(1+e*math.cos(x))**2)
 # conservative closed form uses maximum density instead of integration
 v=d*(1+e)**2/(2*math.pi*math.sqrt(1-e*e))
 # antipodal conjunctions have exact max difference from half an orbit
 sec=(math.asin(e)+e*math.sqrt(1-e*e))/math.pi
 # independent numerical extrema of the half-orbit intervals and short arc
 upper=quad(density,math.pi/2,3*math.pi/2,epsabs=1e-12)[0]-.5
 lower=.5-quad(density,-math.pi/2,math.pi/2,epsabs=1e-12)[0]
 assert abs(sec-upper)<1e-11 and abs(sec-lower)<1e-11
 assert quad(density,math.pi-d/2,math.pi+d/2,epsabs=1e-12)[0]<=v+1e-12
 return v,sec,d
def dist(x,y):return abs(math.remainder(x-y,1.))
results=[];vec=[];group_keys=[]
for s in (99,100):
 b=read(f'../public-s99-s100-tce/S{s}.csv').decode().splitlines();rr=list(csv.DictReader(x for x in b if x.strip()and not x.startswith('#')))
 for x in rr:
  t=int(x['ticid'])
  if t not in bys:continue
  q=bys[t];P0=f(q,'Porb');T0=f(q,'T0');tce=float(x['tce_time0']);pt=float(x['tce_period']);dur=float(x['tce_duration'])/24;assert abs(tce-float(x['tce_time0bt'])-2457000)<1e-5 and dur>0
  # Decimal BJD difference avoids cancellation before conversion.
  delta=float(D(x['tce_time0'])-q['T0']);z=delta/P0;dp=min(dist(z,0),dist(z,.5));ali=min((.5,1.,2.),key=lambda h:abs(pt/(P0*h)-1))
  modes={}
  for name in ('nominal','quoted_box'):
   if name=='nominal': e,i,a,rs=f(q,'e'),f(q,'i'),f(q,'a'),f(q,'R1')+f(q,'R2');te=0.0005
   else:
    # inclination interval closest to 90°, largest e and Rsum, smallest a
    lo=f(q,'i')-f(q,'e_i');hi=f(q,'i')+f(q,'E_i');i=min(max(90.,lo),hi);e=min(.999999,f(q,'e')+f(q,'E_e'));a=f(q,'a')-f(q,'e_a');rs=f(q,'R1')+f(q,'E_R1')+f(q,'R2')+f(q,'E_R2');te=0.0005+f(q,'e_T0')
   assert 0<=e<1 and a>0
   v=bounds(e,i,a,rs);assert v is not None
   dt,sec,d=v
   # Two within-eclipse angle offsets (reference primary and test event).
   # Include half reported TCE duration to avoid equating fit center and contact.
   common=(te+dur/2)/P0+2*dt
   pex=max(0.,dist(z,0)-common);sex=max(0.,dist(z,.5)-common-sec)
   ex=min(pex,sex)
   modes[name]={'p_distance':pex,'s_distance':sex,'outside_both':ex>0,'half_orbit_extra_width':sec,'common_width':common,'unexplained_phase':ex}
   vec.append((len(results),name,e,i,a,rs,P0,delta,dur,te))
  group_keys.append((t,s))
  results.append(dict(sector=s,period_ratio=pt/P0,nearest_alias=ali,period_alias_at_existing_1pct=abs(pt/(P0*ali)-1)<=.01,nearest_half_cycle_phase_distance=dp,epoch_uncertainty_days=f(q,'e_T0'),period_uncertainty_available=False,modes=modes))
assert len(results)==25
with (P/'KOTLIN_INPUT.tsv').open('w')as f0:
 for r in vec:f0.write('\t'.join(map(str,r))+'\n')
out=dict(scope='PUBLIC_OFFICIAL_TCE_ON_SB2_NECESSARY_NOMINAL_PHYSICAL_WINDOW_ONLY',source_sha256=H(src),rows=len(results),unique_hosts=len({t for t,s in group_keys}),unique_host_sectors=len(set(group_keys)),nominal_outside_both_unique_hosts=len({t for (t,s),r in zip(group_keys,results)if r['modes']['nominal']['outside_both']}),nominal_outside_both_unique_host_sectors=len({(t,s)for (t,s),r in zip(group_keys,results)if r['modes']['nominal']['outside_both']}),nominal_primary_possible=sum(r['modes']['nominal']['p_distance']==0 for r in results),nominal_secondary_possible=sum(r['modes']['nominal']['s_distance']==0 for r in results),nominal_additional_possible_due_to_eccentricity=sum(r['nearest_half_cycle_phase_distance']>r['modes']['nominal']['common_width']and not r['modes']['nominal']['outside_both']for r in results),period_alias_compatible=sum(r['period_alias_at_existing_1pct']for r in results),source_pins={k:v for k,v in pins.items()if k in ['table2.txt','../public-s99-s100-tce/S99.csv','../public-s99-s100-tce/S100.csv']},nominal_outside_both=sum(r['modes']['nominal']['outside_both']for r in results),quoted_box_outside_both=sum(r['modes']['quoted_box']['outside_both']for r in results),nominal_alias_compatible_outside=sum(r['period_alias_at_existing_1pct']and r['modes']['nominal']['outside_both']for r in results),quoted_box_alias_compatible_outside=sum(r['period_alias_at_existing_1pct']and r['modes']['quoted_box']['outside_both']for r in results),nominal_secondary_extra_width_range=[min(r['modes']['nominal']['half_orbit_extra_width']for r in results),max(r['modes']['nominal']['half_orbit_extra_width']for r in results)],all_rows=results,period_uncertainty_missing=25,independent_quadrature_parity=True,protected_access=False,photometry_access=False,scientific_association_certified=0,FAP=None,FPP=None,NFPP=None)
print(json.dumps(out,sort_keys=True,indent=2,allow_nan=False))

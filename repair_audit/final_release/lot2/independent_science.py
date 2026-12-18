#!/usr/bin/env python3
"""Scoped validation, Linux/JDK21/Kotlin2.0.21, Python SciPy."""
import hashlib, json, math, os, re, subprocess
from pathlib import Path
from scipy.stats import t as student
root = Path(os.environ.get("SINTESYS_REPO","."))
kotlin = os.environ.get("KOTLIN_BIN","kotlin")
src=root/"app/src/main/java/com/synthesis"
keys=dict(
 constants=("engine/physics/AstrophysicsConstants.kt","36b2ee108c903af5ee5d7012c3377c46f01f9529"),
 mono=("engine/exoplanet/MonoTransitHunterEngine.kt","e53fcf2985f8cf77c61e530b73a060466e54e45e"),
 tsm=("engine/exoplanet/AtmosphericTsmEngine.kt","24748eb53d488076e5a9a0dc19e01a5f27aecaf1"),
 finder=("engine/exoplanet/ExoplanetCandidateFinder.kt","b17160aa9a99c5651b8423f038373f74ee3466ab"),
 model=("domain/model/exoplanet/UnvettedHuntModels.kt","88355ed58c85a077df41798433c49d92fa624a45"),
)
def blob(b): return hashlib.sha1(f"blob {len(b)}\0".encode()+b).hexdigest()
docs={}
for k,(p,h) in keys.items():
 b=(src/p).read_bytes()
 print("SOURCE",k,p,blob(b))
 assert blob(b)==h
 docs[k]=b.decode()
assert "tranzit la apoastru" in docs["mono"]
assert "referință, nu o limită superioară" in docs["mono"]
rows=[
 ["GJ 1132 b",1.19151465,1.83704819,583.8,.2211,9.245,8.322,3229,"Mass",29.6,9.8],
 ["GJ 1214 b",2.733,8.41,567,.2162,9.75,8.782,3101,"Mass",416,41.8],
 ["HD 189733 b",12.66617,359.1479,1209,.75,6.073,5.541,5052,"Mass",853,1150],
 ["L 98-59 c",1.329,2,526,.3155,7.933,7.101,3415,"Mass",30.5,6.9],
 ["TOI-700 d",1.145,1.58,268.8,.4104,9.469,8.634,3459,"M-R relationship",3.7,.1],
 ["WASP-126 b",10.51358773,90.3,1480,1.27,9.962,9.598,5800,"Mass",138,51.8],
]
# NASA TAP captured inputs and archive-calculated metrics, response SHA-256:
# af6cd2a8c44ee967d02ef1c6e1652cbf46553e5637eab789d38c884f12239449.
macro=r'''
val f=ExoplanetCandidateFinder()
val m=MonoTransitHunterEngine(f)
for(e in listOf(0.0,0.1,0.25,0.55,0.8,0.95)) {
 val x=m.analyzeSingleTransit("test","short arc","custom",1000.0,13.0,84.0,5772.0,1.0,1.0,null,4.8,assumedMaxEccentricityForLowerBound=e)
 check(x.lowerPeriodBoundAssumptions.contains("apoastru") && x.lowerPeriodBoundAssumptions.contains("nu o limită superioară"))
 println("MONO|$e|$\{x.circularEstimatedPeriodDays}|$\{x.minimumPeriodDays}")
}
val s=AtmosphericTsmEngine(f)
'''
for n,r,m,t,s,j,k,st,prov,rt,re_ in rows:
 macro+=f'''
 run {{
 val q=s.calculateAtmosphericScore({json.dumps(n)}, "x", {float(r)!r}, {float(m)!r}, {float(t)!r}, {float(s)!r}, {float(j)!r}, {float(k)!r}, {float(st)!r}, {json.dumps(prov)})
 println("TSM|" + q.candidateName + "|" + q.tsmScore + "|" + q.esmScore + "|" + q.isMassEstimated)
 }}
 '''
macro+=r'''
for(d in listOf(1,2,5,10,30,100,1000,10000))
 for(x in listOf(0.0,1e-4,0.1,0.5,1.0,2.0,3.0,5.0,10.0,20.0))
 println("ST|$d|$x|$\{AstrophysicsConstants.studentTTwoTailedPValue(x,d)}")
'''
method=re.search(r"    fun calculateEarthSimilarityIndex\([^\n]*\n[^\n]*\n    \}",docs["finder"]).group().replace("com.synthesis.engine.physics.","")
docs["finder"]="class ExoplanetCandidateFinder {\n"+method+"\n}\n"
imports=sorted({l for d in docs.values() for l in d.splitlines() if l.startswith("import ") and not l.startswith(("import javax.inject.","import com.synthesis."))})
body=['\n'.join(l.replace("@Inject constructor","constructor") for l in d.splitlines() if not l.startswith(("import ","package ","@Singleton"))) for d in docs.values()]
r=subprocess.run([kotlin,"-e","\n".join(imports+body+[macro.replace("$"+"\\{","$"+"{")])],capture_output=True,text=True)
if r.returncode: raise RuntimeError(r.stderr)
dmap={x[0]:x[1:] for x in rows}
gt=1.380649e-23
hc=6.62607015e-34*299792458/(gt*7.5e-6)
merr=[]; terr=[]; serr=[]
for line in r.stdout.splitlines():
 a,*v=line.split("|")
 if a=="MONO":
  e,c,p=map(float,v)
  a_apo = (2/(1+e)-1)  # vis-viva with r_apo=a(1+e), normalized by a_circ
  p2=c*math.sqrt(a_apo**3)
  a_peri = (2/(1-e)-1)
  assert e==0 or p<c<c*math.sqrt(a_peri**3)
  merr.append(abs(p2-p))
  print(line)
 elif a=="TSM":
  n,ts,es,prov=v
  ts,es=float(ts),float(es)
  R,M,T,S,J,K,U,P,rt,re_=dmap[n]
  C=.19 if R<1.5 else 1.26 if R<2.75 else 1.28 if R<4 else 1.15
  tsm=C*R**3*T/M/S**2*10**(-J/5)
  esm=4.29e6*math.expm1(hc/U)/math.expm1(hc/(1.1*T))*(R*6378100/(S*695700000))**2*10**(-K/5)
  terr.append(max(abs(ts/tsm-1),abs(es/esm-1)))
  assert (prov=="true")==(P=="M-R relationship")
  def displayed(value): return float(format(value,".3g")) if value>=100 else round(value,1)
  assert displayed(ts)==rt and displayed(es)==re_, (line,rt,re_)
  print(line)
 elif a=="ST":
  d,x,p=map(float,v)
  expected=2*student.sf(x,int(d))
  serr.append(abs(expected-p))
assert len(merr)==6 and max(merr)<1e-9
assert len(terr)==6 and max(terr)<1e-12
assert len(serr)==80 and max(serr)<1e-8
print("6 apastron estimates; max abs error in days",max(merr))
print("6 real NASA archive rows with 12 matching reported rounded metrics; max unrounded relative formula delta",max(terr))
print("80 Student-t screening p-value checks vs SciPy; max abs difference",max(serr))

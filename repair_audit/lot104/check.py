from collections import Counter,defaultdict
from pathlib import Path
from statistics import mean
from math import floor,sqrt
root=Path(__file__).resolve().parents[2]
def group(rows,half):
 primary,secondary=defaultdict(list),defaultdict(list)
 for t,v in dict(rows).items():
  k=floor(t+.5)
  if -half<=t-k<half:primary[k].append(v)
  elif -half<=t-floor(t)-.5<half:secondary[floor(t)].append(v)
 return [[mean(v) for k,v in primary.items() if k%2==p and len(v)>=2] for p in (0,1)]+[[mean(v) for v in secondary.values() if len(v)>=2]]
counts=Counter()
for binary in (False,True):
 for mask in range(256):
  rows=[(k+j*.0005,.004 if binary and k%2 else .01) for k in range(8) if mask>>k&1 for j in range(4)]
  a,b,_=group(rows+rows,.002)
  if len(a)+len(b)<2:counts['insufficient_repeat']+=1
  elif min(len(a),len(b))<2:counts['unavailable']+=1
  else:
   sigma=abs(mean(a)-mean(b))/(.001*sqrt(.25/len(a)+.25/len(b)))
   assert (sigma>=3)==binary
   counts['different' if sigma>=3 else 'consistent']+=1
assert counts==dict(insufficient_repeat=18,unavailable=252,different=121,consistent=121)
assert group([(-.501,1),(-.499,1),(.499,1),(.501,1),(.504,1)],.002)[2]==[1,1]
assert group([(0,1),(0,1),(.004,1)],.002)[0]==[]
print(counts)
s=next((root/'app').rglob('TessFitsLightCurveEngine.kt')).read_text()
assert 'if (events.size < 2) return null' in s and 'groups.filter { it.size >= 2 }' in s
start = s.index('fun computeOddEvenAndSecondary(')
end = s.index('fun buildPhaseFoldedCurve(', start)
assert 'coerceIn(0.005, 0.08)' not in s[start:end]

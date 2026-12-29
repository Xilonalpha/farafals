import json,glob,math
from scipy.stats import binomtest
a,n=[list(map(json.loads,open(f+'.jsonl'))) for f in ('results','null')]
assert len(a)==len(n)==len({r['tic'] for r in a})==128
assert [x['tic'] for x in a]==[x['tic'] for x in n]
def report(tag,x,lim):
 k=sum(r['passes'] and r['sde']>=lim for r in x)
 ci=binomtest(k,len(x)).proportion_ci()
 print(tag,lim,k,len(x),round(k/len(x),4),[round(i,4) for i in ci])
cal,test=[[r for r in n if r.get('group')==g] for g in ('cal','test')]
cut=sorted([r['sde'] if r['passes'] else 0 for r in cal])[math.ceil(.95*(len(cal)+1))-1]
print('excluded', [r for r in n if 'error' in r])
for group,x in [('observed',a),('calibration',cal),('holdout',test)]:
 for lim in [3,math.nextafter(cut,math.inf)]:report(group,x,lim)
obs=[r for r in a if r['passes']]
eb=set(open('../lot105/targets.txt').read().split())
print('EB snapshot overlap', [r['tic'] for r in obs if str(r['tic']) in eb])
fs=[json.load(open(f)) for f in glob.glob('follow*.json')]
print('follow',len(fs),'missing',[r['tic'] for r in obs if not any(z['tic']==r['tic'] for z in fs)])
for z in fs:
 if z['windows'][0][1]:print(z['tic'],z['windows'])
print('above threshold',[(r['tic'],r['sde']) for r in obs if r['sde']>cut])

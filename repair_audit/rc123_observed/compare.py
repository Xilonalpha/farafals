import json,sys,collections
a={i['file']:i for i in map(json.loads,open(sys.argv[1]))}
k={s[0]:s[1:] for s in map(str.split,open(sys.argv[2]))}
assert set(k)==set(a)
c=collections.Counter()
for f,r in a.items():
 t=k[f]
 c['targets']+=1
 if 'error' in r: c['reference_error']+=1; continue
 c['astropy_within_1pct']+=int(r['relative_error']<=.01)
 if t==['INVALID']:c['invalid']+=1;continue
 assert int(t[0])==int(r['tic_id'].split()[1]) and int(t[1])==int(f.split('-')[1][1:]) and abs(float(t[2])-120)<.5
 c['equal_counts']+=int(int(t[3])==r['n'])
 ok=abs(float(t[4])/r['pl_orbper']-1)<=.01
 c['kotlin_within_1pct']+=int(ok)
 c['significant_and_within_1pct']+=int(ok and t[6]=='SIGNIFICANT_TRANSIT')
 if not ok or t[6]!='SIGNIFICANT_TRANSIT' or r['relative_error']>.01:
  print(r['pl_name'],r['pl_orbper'],r['period'],t[4],t[6])
print(dict(c))

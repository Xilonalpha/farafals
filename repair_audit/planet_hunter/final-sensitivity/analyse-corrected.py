import csv,json,math,collections,pathlib
p=pathlib.Path(__file__).parent
load=lambda n:list(csv.DictReader((p/n).open(),delimiter='\t'))
refs=load('reference.tsv'); catalog=json.loads((p/'nasa-catalog.json').read_text())+json.loads((p/'nasa-pimen.json').read_text()); byname={r['pl_name'].casefold():r for r in catalog};
old=load('initial.tsv');cur=load('corrected.tsv'); allr=old+cur
assert len(old)==20 and len(cur)==100 and all(r['arm']!='ERROR' for r in allr),(len(old),len(cur),[r for r in allr if r['arm']=='ERROR'])
lookup={(r['tic'],r['arm']):r for r in allr};assert len(lookup)==120
for r in refs:
 c=byname['pi men c' if r['planet']=='Pi Mensae c' else r['planet'].casefold()];assert c['tic_id']==f"TIC {r['tic']}";assert abs(float(c['pl_orbper'])/float(r['period'])-1)<.01
 r['depth_ppm']=None if c['pl_trandep'] is None else c['pl_trandep']*10000
 r['depth_group']='UNKNOWN' if r['depth_ppm'] is None else '<100' if r['depth_ppm']<100 else '>30000' if r['depth_ppm']>30000 else '100–30000'
 r['period_group']='<0.6' if float(r['period'])<.6 else '>8' if float(r['period'])>8 else '0.6–8'
def ismatch(x,y):
 try:return abs(float(x)/float(y)-1)<=.01
 except (ValueError,TypeError):return False
def flags(r,arms):
 obs=[lookup[(r['tic'],a)] for a in arms];raw=[o for o in obs if ismatch(o['peakP'],r['period'])];f=[o for o in obs if ismatch(o['fitP'],r['period'])];
 return [bool(raw),bool(f),any(o['A_gate']=='true' for o in f),any(o['B_repeat']=='true' for o in f),any(o['numerical_pass']=='true' for o in f)]
methods={'initial':['INITIAL'],'current_common_agg':['CURRENT_COMMON_AGG'],'current_common_native':['CURRENT_COMMON_NATIVE'],'current_standard':['STANDARD'],'current_review_union':['STANDARD','SHORT_REVIEW','ULTRA_REVIEW']}
print('peak / fit / A-gate / fixed-B / A+B morphology + gate')
for m,a in methods.items():
 print('\n',m)
 for title,sub in [('all',refs),('ordinary_not_cb',[r for r in refs if r['class']!='CB'])]+[(key+':'+value,[r for r in refs if r[key]==value]) for key in ['period_group','depth_group'] for value in dict.fromkeys(r[key] for r in refs)]:
  print(title,len(sub),[sum(flags(r,a)[i] for r in sub) for i in range(5)])
print('\nPER PLANET')
for r in refs:
 print(r['planet'],r['depth_ppm'],r['period'],*[ ''.join('Y' if x else '-' for x in flags(r,a)) for a in methods.values()])
for tic in ['20072363','29706981']:
 print('\nEB',tic)
 for a in ['INITIAL','CURRENT_COMMON_AGG','CURRENT_COMMON_NATIVE','STANDARD','SHORT_REVIEW','ULTRA_REVIEW']:
  r=lookup[(tic,a)];print(a,*[r[k] for k in ['peakP','fitP','SDE','A_gate','A_veto','Bstatus','Bsupport','Bcovered','Bcontrol','B_repeat','B_veto','numerical_pass']])

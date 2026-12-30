import pathlib,hashlib,json,re,decimal,collections,csv,io,itertools,math
import numpy as np
here=pathlib.Path(__file__).resolve().parent;p=json.loads((here/'PLAN.json').read_bytes())
def pin(file,h,size=None):
 b=file.read_bytes();assert hashlib.sha256(b).hexdigest()==h and (size is None or len(b)==size);return b
def num(v):
 if v.lower()=='null':return None
 try:x=float(v);return x if math.isfinite(x) else None
 except ValueError:return None
def tce(x):
 m=re.fullmatch(r'(\d+)-(\d+)',x);assert m;k,n=map(int,m.groups());assert k>0 and n>0;return k,n
stellar={int(x['kepid']):x for x in csv.DictReader(io.StringIO(pin(here.parent/'kepler-dr25-searched/STELLAR_ROWS.csv',p['stellar_sha']).decode()))};assert len(stellar)==200038
f={x['kic'] for x in json.loads(pin(here.parent/'kepler-dr25-searched/PRIVATE_KEPLER_FRAME_AFTER_BLIND_FILTER.json',p['frame_sha']))};a={x['kic'] for x in json.loads(pin(here.parent/'kepler-gaia-dr2-public/PRIVATE_DR2_IDENTITY_FRAME.json',p['alias_sha']))};assert len(f)==1189 and len(a)==809 and a<=f<=set(stellar) and all(stellar[k]['ntce']=='0' for k in f)
scopes={'all_public_detected':None,'cohort_1189':f,'alias_809':a};hosts={g:{}for g in scopes};pc_hosts={g:{}for g in scopes};out={}
def base_tuple(d,score,flags):
 assert d in ('PC','FP') and len(flags)==4 and all(x in ('0','1') for x in flags);sc=decimal.Decimal(score);assert sc.is_finite() and 0<=sc<=1;return d,sc,tuple(map(int,flags))
for g,info in p['run_files'].items():
 raw=pin(here/(g+'.txt'),info['table_sha'],info['table_bytes']);ls=raw.decode().splitlines();declared=int(next(l.split('=')[1] for l in ls if l.startswith('\\nrows =')));assert next(l.split('=')[1].strip() for l in ls if l.startswith('\\runtype ='))==g.upper();i=next(i for i,l in enumerate(ls) if l.startswith('|'));h=ls[i];bars=[j for j,c in enumerate(h) if c=='|'];cols=[h[x+1:y].strip() for x,y in zip(bars,bars[1:])];assert len(cols)==26 and cols[:9]==['TCE_ID','KIC','Disp','Score','NTL','SS','CO','EM','period'];table={}
 for line in ls[i+4:]:
  if not line.strip():continue
  cf=[line[x+1:y].strip() for x,y in zip(bars,bars[1:])];sf=line.split();assert cf==sf and len(sf)==len(cols);r=dict(zip(cols,sf));key=tce(r['TCE_ID']);assert key[0]==int(r['KIC']) and key not in table;table[key]=r
 rv=pin(here/(g+'.rv.txt'),info['rv_sha'],info['rv_bytes']).decode().splitlines();assert rv[0].startswith('#1:TCE');labels={};descr={}
 for line in rv[1:]:
  if not line.strip():continue
  s=line.split(maxsplit=7);assert len(s)>=7;key=tce(s[0]);assert key not in labels;labels[key]=base_tuple(s[2],s[1],s[3:7]);descr[key]=s[7].split('---') if len(s)==8 else []
 common=set(table)&set(labels);missing=set(labels)-set(table);extra=set(table)-set(labels);diff=collections.Counter();
 for key in common:
  r=table[key];lab=base_tuple(r['Disp'],r['Score'],[r[x]for x in ['NTL','SS','CO','EM']]);ref=labels[key]
  diff['disposition']+=lab[0]!=ref[0];diff['score']+=lab[1]!=ref[1];diff['four_flags']+=lab[2]!=ref[2]
 st={'declared_metadata_rows':declared,'actual_metadata_rows':len(table),'official_output_rows':len(labels),'common_TCE_ids':len(common),'metadata_missing_TCE_ids':len(missing),'metadata_only_TCE_ids':len(extra),'common_label_differences':dict(diff),'missing_metadata_PC_count':sum(labels[k][0]=='PC' for k in missing),'missing_metadata_FP_count':sum(labels[k][0]=='FP' for k in missing),'output_unique_hosts':len({k[0] for k in labels}),'output_hosts_not_in_public_stellar':len({k[0] for k in labels}-set(stellar))}
 assert len(labels)==declared and not extra and not any(diff.values())
 st['scopes']={}
 for s,ks in scopes.items():
  kk=[k for k in labels if ks is None or k[0] in ks];tt=[k for k in kk if k in table];hp={k[0]for k in kk};ph={k[0]for k in kk if labels[k][0]=='PC'};hosts[s][g]=hp;pc_hosts[s][g]=ph;cnt=collections.Counter();bins=collections.Counter();periods=[];mes=[];flag=collections.Counter()
  for k in kk:
   lab=labels[k];cnt[lab[0]]+=1
   for name,val in zip(['NTL','SS','CO','EM'],lab[2]):flag[name]+=val
  for k in tt:
   r=table[k];v=num(r['period']);m=num(r['MES']);cnt['valid_period']+=v is not None and v>0;cnt['valid_MES']+=m is not None and m>0
   if v is not None and v>0:
    periods.append(v);b='<10' if v<10 else '10_to_100' if v<100 else '100_to_300' if v<300 else '300_to_500' if v<500 else '>=500';bins[b]+=1;bins['annual_350_to_390']+=350<=v<=390
   if m is not None and m>0:mes.append(m)
  st['scopes'][s]={'released_TCE_events':len(kk),'unique_TCE_hosts':len(hp),'PC_events':cnt['PC'],'FP_events':cnt['FP'],'PC_hosts':len(ph),'events_with_metadata':len(tt),'missing_metadata_events':len(kk)-len(tt),'valid_period':cnt['valid_period'],'valid_MES':cnt['valid_MES'],'median_period_days':float(np.median(periods)) if periods else None,'median_MES':float(np.median(mes)) if mes else None,'period_counts':dict(bins),'flag_counts':dict(flag)}
 out[g]=st
summary={}
for s,rs in hosts.items():
 allh=set().union(*rs.values());counts=collections.Counter(k for hh in rs.values() for k in hh);pcall=set().union(*pc_hosts[s].values());summary[s]={'unique_hosts_with_any_transformed_TCE':len(allh),'host_run_multiplicity':dict(sorted(collections.Counter(counts.values()).items())),'unique_hosts_with_any_PC':len(pcall),'pairwise_host_overlap':{x+'_'+y:len(rs[x]&rs[y])for x,y in itertools.combinations(rs,2)},'unique_transformed_TCE_hosts_without_nominal_TCE':sum(k in stellar and stellar[k]['ntce']=='0' for k in allh)}
 if scopes[s] is not None:summary[s]['frozen_hosts_without_released_transformed_TCE']=len(scopes[s]-allh)
r={'scope':p['scope'],'runs':out,'cross_run_summary':summary,'total_released_robovetter_events':sum(x['official_output_rows']for x in out.values()),'total_metadata_rows':sum(x['actual_metadata_rows']for x in out.values()),'total_missing_metadata_rows':sum(x['metadata_missing_TCE_ids']for x in out.values()),'actual_complete_searched_identity_rosters_available':False,'conditional_TCE_dispositions_not_unconditional_FAP':True,'certified_nulls':0,'protected_data_accessed':False,'targeted_outbound_requests':0,'photometry_downloads':0,'FAP':None,'FPP':None,'NFPP':None}
print(json.dumps(r,sort_keys=True,indent=2,allow_nan=False))

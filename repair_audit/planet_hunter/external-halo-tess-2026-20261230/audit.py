"""Published HALO-TESS appendix full sample metadata. No light curves or protected data."""
import collections,hashlib,html.parser,json,pathlib,re,sqlite3
P=pathlib.Path(__file__).resolve().parent;H=lambda b:hashlib.sha256(b).hexdigest();p=(P/'PLAN.json').read_bytes();plan=json.loads(p);b=(P/'ARTICLE.html').read_bytes();assert H(b)==plan['article_response_sha256'];assert (P/'ARTICLE.transfer').read_text().startswith('http=200 ') and (P/'ARTICLE.exit').read_text().strip()=='0'
class Parser(html.parser.HTMLParser):
 def __init__(self):super().__init__(convert_charrefs=True);self.tables=[];self.t=None;self.r=None;self.c=None
 def handle_starttag(self,tag,attrs):
  if tag=='table':self.t=[]
  elif tag=='tr'and self.t is not None:self.r=[]
  elif tag in ('td','th') and self.r is not None:self.c=[]
 def handle_endtag(self,tag):
  if tag in ('td','th') and self.c is not None:self.r.append(' '.join(''.join(self.c).split()));self.c=None
  elif tag=='tr'and self.r is not None:self.t.append(self.r);self.r=None
  elif tag=='table' and self.t is not None:self.tables.append(self.t);self.t=None
 def handle_data(self,d):
  if self.c is not None:self.c.append(d)
f=Parser();f.feed(b.decode());a=[t for t in f.tables if len(t)==99 and len(t[0])==12 and t[0][2]=='TIC .' and t[0][-1]=='Variability .'];assert len(a)==4 and all(t==a[0]for t in a);rows=[]
for x in a[0][1:]:
 assert len(x)==12 and re.fullmatch(r'[1-9]\d*',x[2]);n,h,p0=map(int,x[8:11]);assert 1<=n<=18 and 0<=h<=n and 0<=p0<=n
 rows.append({'tic':int(x[2]),'N':n,'NH':h,'NP':p0,'variability':x[11]})
assert len(rows)==len({r['tic']for r in rows})==98 and sum(r['N']for r in rows)==411
# All source-level quality counts exact. The two good-sector margins do not disclose the paired sector intersection.
def summarize(rs):
 c=collections.Counter();lab=collections.Counter();
 for r in rs:
  n,h,v=r['N'],r['NH'],r['NP'];lo=max(0,h+v-n);hi=min(h,v);c.update({'hosts':1,'sectors':n,'good_halo_sectors':h,'good_pipeline_sectors':v,'hosts_H_gt_P':h>v,'hosts_H_eq_P':h==v,'hosts_H_lt_P':h<v,'hosts_halo_none':h==0,'hosts_pipeline_none':v==0,'hosts_both_none':h==v==0,'both_good_min':lo,'both_good_max':hi,'halo_only_min':h-hi,'halo_only_max':h-lo,'pipeline_only_min':v-hi,'pipeline_only_max':v-lo,'neither_good_min':n-h-v+lo,'neither_good_max':n-h-v+hi,'variability_nonblank':bool(r['variability']),'EB_label':bool(re.search(r'\bEB\b',r['variability']))});lab[r['variability']or 'UNCLASSIFIED_BLANK']+=1
 return {k:int(v)for k,v in c.items()},dict(lab)
st,labels=summarize(rows);assert st['hosts']==98 and st['sectors']==411
with sqlite3.connect(':memory:')as db:
 db.execute('create table a(tic integer primary key,n integer,h integer,p integer,v text)');db.executemany('insert into a values (?,?,?,?,?)',[(r['tic'],r['N'],r['NH'],r['NP'],r['variability'])for r in rows]);assert db.execute('select count(*),sum(n),sum(h),sum(p),sum(h>p),sum(h=p),sum(h<p) from a').fetchone()==tuple(st[k]for k in ('hosts','sectors','good_halo_sectors','good_pipeline_sectors','hosts_H_gt_P','hosts_H_eq_P','hosts_H_lt_P'));assert db.execute('select sum(max(0,h+p-n)),sum(min(h,p)) from a').fetchone()==(st['both_good_min'],st['both_good_max'])
canonical=(json.dumps(rows,sort_keys=True,separators=(',',':'))+'\n').encode();out=P/'LOCAL_PUBLIC_HALO_98_METADATA.json';out.write_bytes(canonical);out.chmod(0o600)
# Only accept roster if exact prior SHA; never substitute an inferred frame.
weak=P/'LOCAL_RECOVERED_FROZEN_WEAK_50PPM.json';match={'status':'PRIOR_FROZEN_ROSTER_NOT_LOCALLY_RECOVERED','matches':None}
if weak.exists():
 q=weak.read_bytes();assert H(q)=='9e9faab88c819a44f633f3e8eeebce66434a8e9725c8e84684bd04f58b84f7d2';ids=set(json.loads(q));assert len(ids)==25;rs=[r for r in rows if r['tic']in ids];s0,l0=summarize(rs);match={'status':'EXACT_PRIOR_FROZEN_PUBLIC_DIGEST_RESTORED','matches':len(rs),'aggregate_HALO_quality_and_variability':s0,'raw_label_counts':l0}
print(json.dumps({'scope':plan['scope'],'plan_sha256':H(p),'article_sha256':H(b),'duplicate_table_renditions_exact':len(a),'canonical_public_metadata_sha256':H(canonical),'published_whole_sample_counts':st,'published_raw_label_counts':labels,'frozen_weak_25_join':match,'independent_SQLite_count_parity':True,'bounds_not_per_sector_paired_outcomes':True,'good_quality_not_detection_or_null':True,'protected_access':False,'photometry_downloads':0,'scientific_eligible_hosts':0,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))

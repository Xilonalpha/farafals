"""Public product metadata linkage only; neither photometry nor protected data."""
import collections,hashlib,json,pathlib,re,sqlite3
p=pathlib.Path(__file__).parent; sha=lambda x:hashlib.sha256(x).hexdigest()
raw=(p/'REQUESTS.json').read_bytes(); plan=json.loads((p/'PLAN.json').read_bytes());assert sha(raw)==plan['requests_sha256']
src=(p.parent/'public-identity-qualification/CAOM_RESPONSE.json').read_bytes(); assert sha(src)==plan['caom_sha256']
req=json.loads(raw); caom=json.loads(src); obs={r['obsid']:r for r in caom['data'] if r['provenance_name']=='SPOC' and r['t_exptime']==120 and re.fullmatch(r'tess\d+-s\d{4}-\d{16}-\d{4}-s',r['obs_id'])};assert len(obs)==1217
expected=[int(k)for r in req for k in r['params']['obsid'].split(',')];assert sorted(expected)==sorted(obs)and len(set(expected))==len(expected)
a=json.loads((p/'ACQUISITION.json').read_bytes()); complete=[]; db=sqlite3.connect(':memory:');db.executescript('create table observations(id integer primary key,stem text);create table products(parent integer,kind text,filename text,uri text,sz integer,rights text,level integer);')
db.executemany('insert into observations values (?,?)',[(k,v['obs_id'])for k,v in obs.items()])
for i,rec in enumerate(a['receipts'],1):
 assert rec['chunk']==i
 if rec['outcome']!='COMPLETE':break
 b=(p/f'chunk{i:02}.json').read_bytes();assert sha(b)==rec['sha256'];j=json.loads(b);q=j['paging'];assert j['status']=='COMPLETE'and q['pagesFiltered']==1 and q['rows']==q['rowsFiltered']==q['rowsTotal']==len(j['data'])
 ids=set(map(int,req[i-1]['params']['obsid'].split(',')));assert all(r['dataRights']=='PUBLIC' and int(r['parent_obsid']) in ids and int(r['obsID'])in ids and obs[int(r['parent_obsid'])]['obs_id']==r['obs_id']for r in j['data'])
 complete.extend(ids)
 db.executemany('insert into products values (?,?,?,?,?,?,?)',[(int(r['parent_obsid']),r['productSubGroupDescription'],r['productFilename'],r['dataURI'],r['size'],r['dataRights'],r['calib_level'])for r in j['data']])
 rows=j['data']; assert len(rows)==rec['rows']
pairs={}; counts=collections.Counter(); other=collections.Counter()
for oid in sorted(complete):
 stem=obs[oid]['obs_id']; t=int(obs[oid]['target_name'].removeprefix('TIC ')); sec=int(stem.split('-')[1][1:]); rawrows=list(db.execute('select kind,filename,uri,sz,rights,level from products where parent=?',(oid,)))
 matched={}
 for kind,suf in [('LC','_lc.fits'),('TP','_tp.fits')]:
  r=[x for x in rawrows if x[0]==kind and x[1] in (stem+suf,stem+suf+'.gz') and x[2]=='mast:TESS/product/'+x[1] and type(x[3]) is int and x[3]>0 and x[4]=='PUBLIC']
  counts[kind+'_exact_unique']+=len(r)==1;counts[kind+'_ambiguous']+=len(r)>1;counts[kind+'_not_exact']+=len(r)==0
  if len(r)==1:matched[kind]=r[0]
 if len(matched)==2:pairs[oid]={'tic':t,'sector':sec,'lc_name':matched['LC'][1],'tp_name':matched['TP'][1],'lc_bytes':matched['LC'][3],'tp_bytes':matched['TP'][3]}
 other.update(x[0]for x in rawrows)
# Separate independent relational join: product filename identity, full parent and rights.
sql=set(r[0] for r in db.execute("""select o.id from observations o join products l on l.parent=o.id join products p on p.parent=o.id where l.kind='LC' and p.kind='TP' and l.rights='PUBLIC' and p.rights='PUBLIC' and l.sz>0 and p.sz>0 and l.filename in (o.stem||'_lc.fits',o.stem||'_lc.fits.gz') and p.filename in (o.stem||'_tp.fits',o.stem||'_tp.fits.gz') and l.uri='mast:TESS/product/'||l.filename and p.uri='mast:TESS/product/'||p.filename group by o.id having count(*)=1"""));assert sql==set(pairs)
# Public whole catalogue only. Cross-epoch LC+TP pairs are readiness, not independence.
byhost=collections.defaultdict(list)
for r in pairs.values():byhost[r['tic']].append(r)
cross=[];budget=40*1024*1024
for t,r in byhost.items():
 for a0 in r:
  for b0 in r:
   if a0['sector']<=54<b0['sector']:
    n=sum(v[k]for v in [a0,b0]for k in ['lc_bytes','tp_bytes'])
    cross.append((n,t,a0['sector'],b0['sector']))
# Deterministic metadata-only potential pilot, no target ids published or downloaded.
cross.sort()
stat=dict(scope='PUBLIC_CAOM_LC_TP_METADATA_NOT_OBSERVATION_DATA',requested=1217,completed=len(complete),complete_all=len(complete)==1217,product_rows=db.execute('select count(*) from products').fetchone()[0],exact_pair_count=len(pairs),exact_product_counts=dict(counts),product_types=dict(other),hosts_with_pairs=len(byhost),cross_epoch_geometry_pairs=len(cross),cross_epoch_hosts=len({r[1]for r in cross}),cross_epoch_hosts_under_40MiB=len({r[1]for r in cross if r[0]<=budget}),smallest_cross_epoch_pair_bytes=cross[0][0]if cross else None,sqlite_parity=True,FAP=None,FPP=None,NFPP=None,protected_access=False,photometry_access=False,independence_certified=False,source_sha256=sha(src),acquisition_sha256=sha((p/'ACQUISITION.json').read_bytes()))
print(json.dumps(stat,sort_keys=True,indent=2))

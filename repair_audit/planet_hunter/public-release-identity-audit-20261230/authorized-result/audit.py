"""Audit exact public metadata recovery and fail-closed reciprocal bridge count."""
import json,hashlib,pathlib,xml.etree.ElementTree as ET,sqlite3
P=pathlib.Path(__file__).resolve().parent; R=P.parent; H=lambda b:hashlib.sha256(b).hexdigest()
raw=(R/'PROPOSED_QUERY_PLAN.json').read_bytes(); assert H(raw)=='1539314711c6a19f7454b930f265239c2eb48a12966c208e7d3794c3490b0c0a'; plan=json.loads(raw)
inp=(R/'LOCAL_PUBLIC_23_BRIDGE_INPUT.json').read_bytes(); assert H(inp)==plan['source_metadata_sha256']; ids=json.loads(inp); exp={int(v['dr3']) for v in ids}; assert len(exp)==len(ids)==23
def read(q):
 path=R/f'{q}.raw'; body=path.read_bytes(); qry=(R/f'LOCAL_{q}.adql').read_bytes(); assert H(qry)==plan['query_sha256'][q]
 code,size,seconds=(R/f'{q}.transfer').read_text().split(); assert code=='200' and int(size)==len(body) and int((R/f'{q}.exit').read_text())==0
 root=ET.fromstring(body); tag=lambda x:x.tag.split('}')[-1]; query=[x.attrib.get('value') for x in root.iter() if tag(x)=='INFO' and x.attrib.get('name')=='QUERY']; assert len(query)==1 and query[0].strip()==qry.decode().strip()
 status=[x.attrib.get('value') for x in root.iter() if tag(x)=='INFO' and x.attrib.get('name')=='QUERY_STATUS']; fields=[x.attrib['name'] for x in root.iter() if tag(x)=='FIELD']; rows=[[v.text for v in t if tag(v)=='TD']for t in root.iter()if tag(t)=='TR']; assert all(len(v)==len(fields) for v in rows)
 return {'http':int(code),'bytes':len(body),'seconds':float(seconds),'raw_sha256':H(body),'query_sha256':H(qry),'query_echo_exact':True,'query_status':status,'rows':len(rows),'fields':len(fields)},fields,rows
a,fields,rows=read('ASTRO_RESTORE'); assert a['raw_sha256']==plan['previous_ASTRO_raw_sha256']; z=[int(v[fields.index('source_id')]) for v in rows]; assert len(z)==len(set(z))==len(exp)==23 and set(z)==exp
with sqlite3.connect(':memory:') as db:
 db.executescript('create table expected(id integer primary key);create table returned(id integer primary key);'); db.executemany('insert into expected values (?)',[(v,)for v in exp]); db.executemany('insert into returned values (?)',[(v,)for v in z]); assert db.execute('select count(*) from expected join returned using(id)').fetchone()[0]==23
b,fields,rows=read('BRIDGE_COUNT'); assert fields==['n'] and len(rows)==1 and rows[0][0].isdigit(); n=int(rows[0][0]); assert b['query_status']==['OK','OVERFLOW']; admissible=b['query_status']==['OK'] and n<=1000; assert not admissible and not (R/'BRIDGE_ROWS.REQUEST_STARTED').exists()
print(json.dumps({'plan_sha256':H(raw),'astrometry':{**a,'exact_previous_raw_bytes':True,'expected_ID_count':23,'set_match':True,'sqlite_parity':True,'provider_completeness':False},'bridge_count':{**b,'reported_count':n,'provider_complete':False,'admissible_to_enumerate':False,'row_query_executed':False,'reason':'OVERFLOW despite HTTP 200 and numeric count; frozen budget disallows enumeration'},'requests':2,'bridge_pairs_certified':0,'physical_identity_certified':0,'scientific_eligible_hosts':0,'certified_independent_nulls':0,'protected_access':False,'photometry_downloads':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))

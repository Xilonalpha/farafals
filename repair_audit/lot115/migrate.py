from pathlib import Path
import json,re,sqlite3
here=Path(__file__).resolve().parent
root=here.parents[1]
ddl=[]
for name,table in json.loads((here/'room7.json').read_text()).items():
 cols=[]
 for i,(k,t) in enumerate(table['fields']):
  kind={'String':'TEXT','Double':'REAL','Float':'REAL'}.get(t.rstrip('?'),'INTEGER')
  cols.append(k+' '+kind+('' if t.endswith('?') else ' NOT NULL')+(' PRIMARY KEY' if not i else ''))
 ddl.append('CREATE TABLE '+name+' ('+', '.join(cols)+')')
if not (here/'v7.sql').exists(): (here/'v7.sql').write_text(';\n'.join(ddl)+';\n')
assert (here/'v7.sql').read_text()==';\n'.join(ddl)+';\n'
s=next((root/'app/src/main').rglob('SynthesisDatabase.kt')).read_text()
def sql(name):
 part=s.split('val MIGRATION_'+name+' =')[1].split('val MIGRATION_')[0]
 return [m[1] or m[2] for m in re.finditer(r'db\.execSQL\(\s*(?:"""(.*?)"""|"([^"\n]*)")',part,re.S)]
for mask in range(4):
 c=sqlite3.connect(':memory:')
 c.execute('PRAGMA foreign_keys=ON')
 c.executescript((here/'v7.sql').read_text())
 for bit,col in enumerate(('raDeg','decDeg')):
  if mask&(1<<bit):c.execute('ALTER TABLE pure_tic_candidates ADD COLUMN '+col+' REAL')
 for table in json.loads((here/'room7.json').read_text()):
  cols=list(c.execute('pragma table_info('+table+')'))
  row=['record' if x[2]=='TEXT' else 1 for x in cols]
  if table=='pure_tic_candidates':row[0]='12345678'
  c.execute('insert into '+table+' values ('+','.join('?'*len(row))+')',row)
 for q in sql('7_8'):c.execute(q)
 if not mask:
  snapshot=sqlite3.connect(':memory:');c.commit();c.backup(snapshot)
  try:
   for q in sql('8_9'):snapshot.execute(q)
  except sqlite3.OperationalError as ex:assert 'no such column: raDeg' in str(ex)
  else:raise AssertionError('old failure not reproduced')
  snapshot.close()
 for bit,col in enumerate(('raDeg','decDeg')):
  if not mask&(1<<bit):
   q='ALTER TABLE pure_tic_candidates ADD COLUMN '+col+' REAL'
   assert q in s;c.execute(q)
 copy=re.search(r'val preserveCacheMetadata = """(.*?)"""',s,re.S)[1]
 c.execute(copy)
 for m in ('8_9','9_10','10_11'):
  for q in sql(m):c.execute(q)
 assert c.execute('select raDeg,decDeg,sourceKey from pure_tic_candidates').fetchone()==(1 if mask&1 else None,1 if mask&2 else None,'')
 assert c.execute('select discoveryYear,scoreReasoningJoined,cachedAtTimestamp from legacy_cache_metadata_v7').fetchone()==(1,'record',1)
 for t in json.loads((here/'room7.json').read_text()):assert c.execute('select count(*) from '+t).fetchone()==(1,)
 assert list(c.execute('pragma foreign_key_check'))==[] and c.execute('pragma integrity_check').fetchone()==('ok',)
 c.close()
print('PASS SQLite 7-11: 4 layouts, 10 tables, auxiliary metadata, missing columns, FK, integrity')

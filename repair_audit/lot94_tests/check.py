import sqlite3,json,re,pathlib
root=pathlib.Path(__file__).resolve().parents[2]
schema=json.loads((root/'app/schemas/com.synthesis.data.local.SynthesisDatabase/8.json').read_text())['database']
s=(root/'app/src/main/java/com/synthesis/data/local/SynthesisDatabase.kt').read_text()
c=sqlite3.connect(':memory:');c.execute('PRAGMA foreign_keys=ON')
for e in schema['entities']:
 c.execute(e['createSql'].replace('${TABLE_NAME}',e['tableName']))
c.execute("INSERT INTO investigations VALUES ('i','t','q','ACTIVE',1,1,1,1,0.5)")
for id,parent in [('valid','i'),('orphan','missing')]:
 c.execute('INSERT INTO anomalies VALUES (?,?,?,?,?,?,?,?,?,?)',(id,parent,'o',1,2,1,100,50,'[]','LOW'))
t='pure_tic_candidates'
info=lambda:list(c.execute('pragma table_info('+t+')'))
row=['test' if col[2]=='TEXT' else 1 for col in info()]
row[0]='12345678'
c.execute('insert into '+t+' values ('+','.join('?'*len(row))+')',row)
for name in ['7_8','8_9','9_10','10_11']:
 part=s.split('val MIGRATION_'+name+' =')[1].split('val MIGRATION_')[0]
 for m in re.finditer(r'db\.execSQL\(\s*(?:"""(.*?)"""|"([^"\n]*)")',part,re.S): c.execute(m.group(1) or m.group(2))
assert c.execute('SELECT id FROM anomalies').fetchall()==[('valid',)]
assert c.execute('SELECT * FROM legacy_orphan_anomalies').fetchall()==[('orphan','missing','o',1.,2.,1.,100.,50.,'[]','LOW')]
assert c.execute('PRAGMA foreign_key_check').fetchall()==[]
c.execute("DELETE FROM investigations WHERE id='i'")
assert c.execute('SELECT count(*) FROM anomalies').fetchone()==(0,)
assert c.execute('SELECT count(*) FROM legacy_orphan_anomalies').fetchone()==(1,)

assert c.execute("select ticId, sourceKey from pure_tic_candidates").fetchall()==[('12345678','')]
assert c.execute('pragma integrity_check').fetchone()==('ok',)
assert c.execute('pragma foreign_key_check').fetchall()==[]
print('PASS: migration SQL 7 to 11 using v8 table definitions without indices, legacy TIC, anomalies, quarantine, foreign keys, integrity')

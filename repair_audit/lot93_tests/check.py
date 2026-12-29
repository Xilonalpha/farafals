from pathlib import Path
import json,re,sqlite3
root=Path(__file__).resolve().parents[2]
schema=json.loads(next((root/'app/schemas').rglob('9.json')).read_text())['database']
t='pure_tic_candidates'
db=sqlite3.connect(':memory:')
# 9 -> 10 only changes anomaly storage
db.execute(next(e['createSql'] for e in schema['entities'] if e['tableName']==t).replace('${TABLE_NAME}',t))
info=lambda:list(db.execute('pragma table_info('+t+')'))
row=['abc' if x[2]=='TEXT' else 1 if x[3] else None for x in info()]
def insert(values):
 db.execute('insert into '+t+' values ('+','.join('?'*len(values))+')',values)
insert(row)
def rows():return list(db.execute('select * from '+t))
before=dict(zip([x[1] for x in info()],rows()[0]))
s=next((root/'app/src/main').rglob('SynthesisDatabase.kt')).read_text().split('val MIGRATION_10_11 =')[1].split('val MIGRATION_7_8')[0]
sql=re.findall(r'db.execSQL\(("""[\s\S]*?"""|"[^"]*")\)',s)
assert len(sql)==4
for q in sql:db.execute(q.strip('"'))
assert dict(zip([x[1] for x in info()],rows()[0]))==dict(before,sourceKey='')
assert [x[1] for x in sorted(info(),key=lambda x:x[5]) if x[5]]==['ticId','sector','name','sourceKey']
for k in ('A','B'):insert(rows()[0][:-1]+(k,))
assert len(rows())==3
try:insert(rows()[0])
except sqlite3.IntegrityError:pass
else:raise AssertionError
assert db.execute('pragma integrity_check').fetchone()==('ok',)
print('PASS SQLite: legacy values including NULL, four-key PK, distinct candidates, duplicate rejected, integrity')

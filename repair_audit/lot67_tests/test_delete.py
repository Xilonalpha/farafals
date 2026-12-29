import sqlite3,re,pathlib
root=pathlib.Path(__file__).resolve().parents[2]
s=(root/'app/src/main/java/com/synthesis/data/local/dao/InvestigationDao.kt').read_text()
q=re.search(r'@Query\("(DELETE FROM investigations.*?)"\)',s).group(1)
c=sqlite3.connect(':memory:');c.execute('CREATE TABLE investigations(id TEXT PRIMARY KEY)')
tables=['observations','anomalies','hypotheses','evidence_nodes','discoveries']
for t in tables:c.execute(f'CREATE TABLE {t}(investigationId TEXT)')
for t in tables:
 c.execute('INSERT INTO investigations VALUES (?)',(t,));c.execute(f'INSERT INTO {t} VALUES (?)',(t,));assert c.execute(q,{'id':t}).rowcount==0;print(t,'PASS')
c.execute("INSERT INTO investigations VALUES ('empty')");assert c.execute(q,{'id':'empty'}).rowcount==1;print('empty PASS')
assert c.execute(q,{'id':'missing'}).rowcount==0;print('missing PASS')

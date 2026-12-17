import sqlite3
c=sqlite3.connect(':memory:')
c.executescript('CREATE TABLE cache(source TEXT, id TEXT, stamp INTEGER, PRIMARY KEY(source,id)); INSERT INTO cache VALUES (\'a:b\',\'c\',1),(\'a\',\'b:c\',2);')
c.execute('DELETE FROM cache WHERE rowid NOT IN (SELECT rowid FROM cache ORDER BY stamp DESC,rowid DESC LIMIT 1)')
assert c.execute('SELECT source,id FROM cache').fetchall()==[('a','b:c')]
c.executescript('CREATE TABLE parent(id TEXT PRIMARY KEY, value TEXT); CREATE TABLE child(id TEXT REFERENCES parent(id) ON DELETE CASCADE); PRAGMA foreign_keys=ON; INSERT INTO parent VALUES (\'a\',\'old\'); INSERT INTO child VALUES (\'a\'); INSERT INTO parent VALUES (\'a\',\'new\') ON CONFLICT(id) DO UPDATE SET value=excluded.value;')
assert c.execute('SELECT count(*) FROM child').fetchone()==(1,)
print('2/2 SQLite semantic checks PASS')

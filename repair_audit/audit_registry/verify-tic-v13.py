"""Run production ALTER statements against the exported previous SQLite schema."""
from pathlib import Path
import sqlite3, json, re
root = Path(__file__).resolve().parents[2] / 'app'
schemas = root / 'schemas/com.synthesis.data.local.SynthesisDatabase'
table = 'pure_tic_candidates'
def schema(version):
    entities = json.loads((schemas / f'{version}.json').read_text())['database']['entities']
    db = sqlite3.connect(':memory:')
    sql = next(e['createSql'] for e in entities if e['tableName'] == table)
    db.execute(sql.replace('${TABLE_NAME}', table))
    return db
def columns(db):
    return db.execute('pragma table_info(pure_tic_candidates)').fetchall()
old = schema(12)
target = schema(13)
values = tuple('historical-' + name if kind == 'TEXT' else 1 for _,name,kind,*_ in columns(old))
old.execute('insert into pure_tic_candidates values (' + ','.join('?'*len(values)) + ')', values)
source = (root / 'src/main/java/com/synthesis/data/local/SynthesisDatabase.kt').read_text()
commands = re.findall(r'db.execSQL\("(ALTER TABLE pure_tic_candidates ADD COLUMN [^"]+)"\)', source.split('val MIGRATION_12_13 =',1)[1].split('\n        }',1)[0])
assert len(commands) == 5
with old:
    for command in commands:
        old.execute(command)
assert columns(old) == columns(target)
assert old.execute('select * from pure_tic_candidates').fetchall() == [values + (None,)*5]
print('PASS SQLite 12 to 13: preserved legacy row and five unknown values')

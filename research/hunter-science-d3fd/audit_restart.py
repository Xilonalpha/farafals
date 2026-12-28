"""Verify independent process logs, custody, scores, JNI and decision differences."""
import re,sys,json,hashlib
from pathlib import Path
src=Path(__file__).resolve().parents[1]/'hunter-completion-8d86'
sys.path.insert(0,str(src))
from audit_pairs import kernel,H,raw
if not __debug__:raise RuntimeError('Assertions required')
def code(name,h):
    data=raw(src/name)
    assert H(data)==h
    return data.decode().split("if __name__==")[0]
def functions():
    # Keep the original readers, removing the expectation of a cooperative yield record.
    s=code('resume_diff.py','12079f1b7a1af2370a0ae6e176ff3ad4a32a405b1ce4372e07690524f8ec05c8')
    s=s[:s.index('    assert {k for k in l')]+'''    assert l==r
    decisions=[base/(str(tic)+'-'+mode)/'decision.json' for mode in ('resume','continuous')]
    a,b=map(data,decisions)
'''+s[s.index('    assert a[\'tic\']'):]
    s=s.replace("len(l)-2","len(l)").replace("l['decision.json']","digest(decisions[0])").replace("r['decision.json']","digest(decisions[1])")
    reader={}
    exec(s,reader)
    s=code('android_audit.py','e8e8c735f5b5f5213b43123c22a14cf7603a87d281eaa4b6b58f724ed8f181ff')
    s=s[:s.index('    case=root/')]+'''    suffix='-single' if tic==388104525 else ''
    case=root/(str(tic)+suffix)
    decision=root/(str(tic)+('-continuous' if suffix else '-resume'))/'decision.json'
    data=read(decision)
    assert tic==data['tic']
'''+s[s.index('    assert not data[\'promotion\']'):]
    s=s.replace("H(raw(case/'decision.json'))","H(raw(decision))")
    owner={}
    exec(s,owner)
    return reader['compare'],owner['check']
def run(work,archive,b):
    compare,check=functions()
    fold=kernel(work/'fold.so')
    rows=[]
    for t in (167549764,260371854,279090383,350843855,388104525):
        logs={}
        for m in (['continuous'] if t==388104525 else ['stop','resume','continuous']):
            p=b/f'{t}-{m}.log'
            log=p.read_text()
            pid=int(re.search(r'pid=(\d+)',log)[1])
            wm=None
            if m=='stop':
                assert 'HALT_AFTER_JNI_A files=2' in log
                seal=(b/f'{t}.sealed').read_text().splitlines()
                assert int(seal[0])==pid and len(seal)==3
                for item in seal[1:]:
                    path,sha,mtime=item.split()
                    f=b/str(t)/path
                    assert f.is_relative_to(b/str(t)) and '..' not in f.parts
                    assert H(raw(f))==sha and f.stat().st_mtime_ns//1000000==int(mtime)
            else:
                assert 'OK (1 test)' in log and 'Exception' not in log
                wm=re.search(r'WORKMANAGER=SUCCEEDED ([0-9a-f-]{36})',log)[1]
            logs[m]=dict(pid=pid,work_succeeded=wm,sha256=H(raw(p)))
        assert len(set(q['pid'] for q in logs.values()))==len(logs)
        r=check(b,archive,t,fold)
        r['processes']=logs
        if t!=388104525:r['comparison']=compare(b,t)
        rows.append(r)
    return dict(cases=rows,periods=sum(g['periods'] for row in rows for g in row['grids']),
        identical_files=sum(r['comparison']['identical_files'] for r in rows[:-1]),
        finite=sum(g['finite'] for row in rows for g in row['grids']),jni=sum(row['jni_ranks'] for row in rows),
        workmanager='AndroidX 2.10.5, in-memory test DB, new work request per process',
        device=False,full_worker=False,terminal_family_statistic=None,calibration_eligible=False)
if __name__=='__main__':print(json.dumps(run(*map(Path,sys.argv[1:])),indent=2,allow_nan=False))

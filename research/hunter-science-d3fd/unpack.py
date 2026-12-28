"""Verify the frozen public evidence before extraction. Destination must be new."""
import hashlib,json,os,sys,zipfile,shutil
from pathlib import Path
if not __debug__:raise RuntimeError('Assertions required')
def digest(p):
    with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
archive,out=map(Path,sys.argv[1:])
assert digest(archive)=='ee8bc7484149f848dc524dfbe02cf1bc7e95561906ca2f6e08b9f4425977d50b'
out.mkdir()
with zipfile.ZipFile(archive) as z:
    dates=json.loads(z.read('MTIME_NS.json'))
    sums={k:h for h,k in (l.split('  ') for l in z.read('SHA256SUMS').decode().splitlines())}
    assert len(sums)==2343 and set(sums)==set(dates)|{'MTIME_NS.json'}
    assert set(z.namelist())==set(sums)|{'SHA256SUMS'} and len(z.namelist())==2344
    for name in z.namelist():
        assert not Path(name).is_absolute() and '..' not in Path(name).parts
        p=out/name
        p.parent.mkdir(parents=True,exist_ok=True)
        with z.open(name) as a,p.open('xb') as b:shutil.copyfileobj(a,b)
        if name in sums:assert digest(p)==sums[name]
        if name in dates:
            os.utime(p,ns=(dates[name],dates[name]))
            assert p.stat().st_mtime_ns==dates[name]
# Reproduce the original relative layout without symlinks.
shutil.copytree(out/'proof/tpf',out/'proof/final/tpf')
print('OK',len(sums),'checksums,',len(dates),'file times')

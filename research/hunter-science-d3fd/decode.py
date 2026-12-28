"""Decode the bounded PUBLIC_ROW records from the public input workflow log."""
import hashlib,sys,base64,zlib,json
from pathlib import Path
if not __debug__:raise RuntimeError('Assertions required')
def decode(filename):
    seen={};out={}
    for line in Path(filename).read_text().splitlines():
        if 'PUBLIC_ROW ' not in line and len(line.split())!=5:continue
        row=line.split('PUBLIC_ROW ')[-1].strip()
        tag,offset,size,digest,b=row.split()
        record=seen.setdefault(tag,['',size,digest])
        assert record[1:]==[size,digest] and int(offset)==len(record[0])
        record[0]+=b
    for tag,(b,size,h) in seen.items():
        assert int(size)==len(b)
        raw=zlib.decompress(base64.b64decode(b,validate=True))
        assert hashlib.sha256(raw).hexdigest()==h
        out[tag]=json.loads(raw)
    assert out
    return out
if __name__=='__main__':print(json.dumps(decode(sys.argv[1]),separators=(',',':'),allow_nan=False))

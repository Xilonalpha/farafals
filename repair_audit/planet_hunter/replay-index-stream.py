"""Check the exact production stream reader against independent STScI command pairs."""
import hashlib
import pathlib
import subprocess
import sys
import tempfile

root=pathlib.Path(sys.argv[1])
root.mkdir(parents=True,exist_ok=True)
here=pathlib.Path(__file__).parent
files=[]
expected=[]
for sector,checksum in [
    (1,'58898c39cec4fb55363c976ee21a3aad595868a25fcec4f4782178f42fabaa83'),
    (2,'9d02be8d18750dfef9dbed2af1306d9c3c314b9073b0fc21491fb4a36ed28a25'),
    (97,'5302154092858f40f99833f3c2af5d161e956649787fc24db3007b87e1dd7344'),
    (98,'cf74aecffe43df81b9c4ac7dab1ec70be65ff24741c8f66910987ef0c427c1b9')]:
    f=root/f'{sector}.sh'
    url=f'https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_{sector}_lc.sh'
    if not f.exists():
        subprocess.run(['curl','-fsS','--max-time','90',url,'-o',str(f)],check=True)
    assert hashlib.sha256(f.read_bytes()).hexdigest()==checksum
    files.append(f)
    names={}
    with f.open() as fp:
        assert next(fp).strip()=='#!/bin/sh'
        for line in fp:
            tokens=line.split()
            filename=tokens[-2]
            assert tokens[-1].endswith('/'+filename) and filename.endswith('-s_lc.fits')
            assert filename.split('-')[1]==f's{sector:04}'
            tic=int(filename.split('-')[2])
            names.setdefault(tic,set()).add(filename)
    rows=[f'{sector}\t{tic}\t{next(iter(products))}' for tic,products in names.items() if len(products)==1]
    expected.extend(rows)
    print(sector,len(rows),checksum)
with tempfile.TemporaryDirectory() as td:
    jar=pathlib.Path(td)/'reader.jar'
    subprocess.run(['kotlinc','-include-runtime','-d',jar,here/'IndexStreamReplay.kt',
        'app/src/main/java/com/synthesis/engine/xilon/PlanetHunterPolicy.kt'],check=True)
    actual=subprocess.check_output(['java','-Xmx32m','-jar',jar,*files],text=True).splitlines()
    assert expected==actual
    print('Exact ordered records',len(expected))

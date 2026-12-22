"""Reacquire pinned real STScI inputs; no substitutions for unavailable products."""
import csv, hashlib, subprocess, sys
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor

here = Path(__file__).resolve().parent
root = Path(sys.argv[1]).resolve()
data = root / 'data'
index = root / 'index'
data.mkdir(parents=True, exist_ok=True)
index.mkdir(parents=True, exist_ok=True)
rows = list(csv.DictReader((here / 'panel.tsv').open(), delimiter='\t'))

def get(item):
    path, url, expected = item
    if not path.is_file():
        temp = path.with_suffix(path.suffix + '.part')
        subprocess.run(['curl', '-fsSL', '--proto', '=https', '--proto-redir', '=https',
                        '--max-time', '90', '--retry', '2', url, '-o', str(temp)], check=True)
        if hashlib.sha256(temp.read_bytes()).hexdigest() != expected:
            raise ValueError(f'Unexpected SHA-256: {path.name}')
        temp.replace(path)
    if hashlib.sha256(path.read_bytes()).hexdigest() != expected:
        raise ValueError(f'Unexpected SHA-256: {path.name}')
    return path.name

jobs = []
for r in rows:
    tic = r['tic'].zfill(16)
    for side in 'AB':
        name = r['file' + side]
        sector = int(r['sector' + side])
        uri = f'https://archive.stsci.edu/missions/tess/tid/s{sector:04d}/' + '/'.join(tic[i:i+4] for i in range(0,16,4)) + '/' + name
        jobs.append((data / name, uri, r['sha' + side]))
for s, name, digest in [
    (97,'stdatu.stsci.edu.sh','5302154092858f40f99833f3c2af5d161e956649787fc24db3007b87e1dd7344'),
    (98,'stdatu.stsci.edu-98.sh','cf74aecffe43df81b9c4ac7dab1ec70be65ff24741c8f66910987ef0c427c1b9')]:
    jobs.append((index / name, f'https://stdatu.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_{s}_lc.sh',digest))
with ThreadPoolExecutor(max_workers=8) as pool:
    for name in pool.map(get, jobs):
        print(name)

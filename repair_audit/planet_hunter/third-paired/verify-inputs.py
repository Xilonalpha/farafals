"""Reconcile local pinned target metadata against archived upstream inputs."""
from pathlib import Path
import csv, json, hashlib, sys
import numpy as np
from astropy.io import fits
p = Path(__file__).parent
metadata = Path(sys.argv[1])
for line in (p/'source-sha256.txt').read_text().splitlines():
    sha,name = line.split()
    assert hashlib.sha256((metadata/Path(name).name).read_bytes()).hexdigest()==sha
nasa = {r['pl_name']:r for r in json.loads((metadata/'nasa.json').read_text())}
eb = {r['tess_id']:r for r in csv.DictReader((metadata/'eb.csv').open())}
seen = set()
print('tic\tsector\tfinite_quality0\tinvalid_errors\tsha256')
for folder,data in [(p,Path(sys.argv[2])),(p/'holdout',Path(sys.argv[3]))]:
    selection = {r['tic']:r for r in csv.DictReader((folder/'selection.tsv').open(),delimiter='\t')}
    for row in csv.DictReader((folder/'manifest.tsv').open(),delimiter='\t'):
        tic = row['tic']
        assert tic not in seen
        seen.add(tic)
        target = selection[tic]
        if target['stratum'].startswith('EB'):
            assert float(eb[tic]['period']) == float(target['referencePeriod'])
        else:
            star=nasa[target['label']]
            assert star['tic_id'].split()[-1]==tic
            assert float(star['pl_orbper'])==float(target['referencePeriod'])
            assert float(star['pl_trandep'])*10000==float(target['referenceDepthPpm'])
        for side in 'AB':
            path=data/row['file'+side]
            sha=hashlib.sha256(path.read_bytes()).hexdigest()
            assert sha==row['sha'+side]
            with fits.open(path) as hdus:
                hdr=hdus[0].header
                assert int(hdr['TICID'])==int(tic) and int(hdr['SECTOR'])==int(row['sector'+side])
                d=hdus[1].data
                good=(d['QUALITY']==0)&np.isfinite(d['TIME'])&np.isfinite(d['PDCSAP_FLUX'])
                e=d['PDCSAP_FLUX_ERR']
                print(tic,hdr['SECTOR'],good.sum(),(good&(~np.isfinite(e)|(e<=0))).sum(),sha,sep='\t')
assert len(seen)==19

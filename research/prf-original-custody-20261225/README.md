# Original official TESS PRF calibration models (research custody)

This directory preserves the exact 12 original FITS files recovered from the official MAST TESS mission calibration-model archive (start_s0004) and the original `MODEL-CUSTODY.jsonl` receipt manifest. No data have been transformed or generated. The input archive was already verified after retrieval and independently re-read.

- Original retrieval: GitHub Actions run [51800621839](https://github.com/Xilonalpha/farafals/actions/runs/51800621839), job 160142736320, commit fb2d7fabc4cadc354782cd7c6598238fc54be38c.
- Original Actions artifact: 17854965226, 2,492,861 bytes, SHA-256 `9cc9d2542cb44b5244c2041ef1073ddf56e5282828bd9c120fb603af89ab81ab`.
- Exact receipt manifest SHA-256 `91abea625856c1f998e7d988f8bfeaa20e98793795f5560d177fa8fe8d7c2e4c`. Each receipt gives the original official MAST URL, file size and independently measured SHA-256.
- 12 files of 230,400 bytes each, total 2,764,800 bytes of FITS. All exact archive member sizes, CRCs and SHA-256 matched independently. All 24 HDU-level CHECKSUM and DATASUM declarations are absent, not validated; original provider custody and structural model checks are separate. No per-source astronomy metadata or observation files are included.

## Attribution and data terms

These are official TESS mission PRF calibration files supplied through the Mikulski Archive for Space Telescopes (MAST), not community-provided High-Level Science Products. TESS is funded by NASA's Science Mission Directorate. The [MAST Data Use Policy](https://archive.stsci.edu/publishing/data-use) explains the public-domain/CC0 policy for public mission data and the listed exceptions. The [NASA TESS FAQ](https://heasarc.gsfc.nasa.gov/docs/tess/faq.html) confirms TESS data become public at MAST and gives attribution guidance. The [official MAST PRF model notebook](https://spacetelescope.github.io/mast_notebooks/notebooks/TESS/interm_tess_prf_retrieve/interm_tess_prf_retrieve.html) documents this model family and file conventions. Acknowledge TESS, NASA and MAST if using these data in scholarly work. The original data terms are separate from the software repository's license. No NASA, STScI or MAST endorsement is implied.

## Readback

From this directory, verify the receipt and every file without altering the originals:

```sh
python3 - <<'PY'
import hashlib, json, pathlib
p = pathlib.Path('MODEL-CUSTODY.jsonl')
assert hashlib.sha256(p.read_bytes()).hexdigest() == '91abea625856c1f998e7d988f8bfeaa20e98793795f5560d177fa8fe8d7c2e4c'
rows = [json.loads(line) for line in p.read_text().splitlines()]
assert len(rows) == len({row['filename'] for row in rows}) == 12
assert set(path.name for path in pathlib.Path('.').glob('*.fits')) == {row['filename'] for row in rows}
for row in rows:
    path = pathlib.Path(row['filename'])
    assert path.is_file() and not path.is_symlink() and path.stat().st_size == row['bytes']
    with path.open('rb') as f:
        assert hashlib.file_digest(f, 'sha256').hexdigest() == row['sha256']
print('12/12 original PRF files verified')
PY
```

This is research calibration-file custody only. The retrieval verified three exact LC metadata/aperture masks and nominal model-grid positions for 25 historical public objects, but did not persist actual per-source WCS and covariance or establish physical source location, absolute throughput/tail uncertainty, photometric contamination exclusion, FAP/FPP/NFPP, or planet discovery. All 22 candidate nearby sources remain unresolved. No production application changes, no APK, no release/signing/publication, no additional provider requests.

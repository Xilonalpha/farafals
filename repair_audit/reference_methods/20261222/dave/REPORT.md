# Original DAVE Model-Shift photometric replay

Use the [DAVE source](https://github.com/exoplanetvetting/DAVE/tree/aea19a30d987b214fb4c0cf01aa733f127c411b9)
at aea19a30d987b214fb4c0cf01aa733f127c411b9, specifically
[vetting/modshift.cpp](https://github.com/exoplanetvetting/DAVE/blob/aea19a30d987b214fb4c0cf01aa733f127c411b9/vetting/modshift.cpp),
SHA-256 c8b514d4fa199f5cbea1ca5fcbb153a437008ef8382f542a9c44c851d48159b8.
The top-level [MIT license](https://github.com/exoplanetvetting/DAVE/blob/aea19a30d987b214fb4c0cf01aa733f127c411b9/LICENSE)
SHA-256 is bcce66a93f3df36916b79cea3959949818797b17d38a5f4c0dad5236a79f74f0.
The Python wrapper is Python 2 syntax and delegates the core numeric work to
this executable. The replay compiles and executes the original C++,
not an algorithm port and not the full DAVE pipeline. No pixel or centroid
vetting was executed. Be aware this implementation uses shell utilities and
fixed 100,000-point arrays; external raw paths/UI input must not be sent to it.
The adapter supplies fixed safe basenames and keeps each input below the
source capacity. No Android/NDK build or integration.

The parent `hunter-ou-reference` replay derives data from 14 SHA-verified
original TESS SPOC PDCSAP native-120 MAST FITS: 7 selected TICs across
separate A/B sectors, 224,028 accepted samples. Use the same frozen A
period, epoch, duration and nominal model depth in B; no catalogue
replacement or retrospective centering. The adapter sends BTJD,
already zero-centered detrended flux, and a negative exposure-averaged
trapezoid as the external (not observed) transit template. Model-Shift
then internally rescales the template and scans for other phases, so this
is a vetting diagnostic at fixed ephemeris, not blind recovery. Upstream
uses unweighted points, inbuilt outlier handling and its nominal white/red
noise measures. B is distinct photometry, but the B diagnostic uses B
flux to measure amplitudes/non-primary phases. An early adapter mistakenly
subtracted 1 from an already-zero baseline; its output is excluded from
all results and kept as `invalid-adapter-minus-one.tsv`.

All 14 inputs returned finite numeric output. Selected held-out figures
(see complete TSV and original output field positions in the DAVE wrapper):

| TIC / planet | Primary | Secondary | Sec. phase (cycles) | Sec. fitted depth (ppm) | Odd/even |
|---|---:|---:|---:|---:|---:|
| TOI-431 b | 23.78 | 2.23 | .409 | 25 | 1.46 |
| EB 20072363 | 80.29 | 43.21 | .513 | 1478 | .95 |
| EB 29706981 | 83.62 | 43.03 | .510 | 1817 | .49 |
| LHS 3844 b | 44.45 | 2.42 | .270 | 255 | 1.87 |
| EB 309658221 | 284.35 | 6.30 | .601 | 495 | 60.63 |
| EB 53847727 | 126.43 | 3.11 | .474 | 51 | 3.58 |
| TOI-519 b | 1.42 | 5.74 | -.076 | 5311 | 1.39 |

Primary, secondary and odd/even here are the original numerical diagnostic
values, not calibrated evidence or probability. EB 53847727 odds/evens
35.96 in A versus 3.58 in B show why one metric on one sector cannot
replace existing checks. TOI-519 b strong feature off nominal timing in
B is not recovery of the held-out prediction. No veto thresholds are
adopted. Read [Thompson et al. DR25 §A.3.4](https://doi.org/10.3847/1538-4365/aab4f9)
and the [NASA-listed DAVE resources](https://heasarc.gsfc.nasa.gov/docs/tess/data-analysis-tools.html)
for background, not transferable thresholds. Output table headers preserve
raw metrics only; nothing is used for FAP or new-candidate promotion.

Reproduce with g++ 14.2.0 and NumPy 2.3.5:
  g++ -std=c++11 -O2 -Wno-unused-result -o modshift-dave dave/vetting/modshift.cpp
  OPENBLAS_NUM_THREADS=1 python replay.py > results.tsv

Separate upstream check: the later author-maintained
[Model-Shift repository](https://github.com/JeffLCoughlin/Model-Shift/tree/53c4f916288f844b3f518e9f190e63087067bf0e)
is MIT, and its newer CLI fixture KOI-1126.01 exactly reproduced all documented
numbers using g++ -include cmath -std=c++11 -O2 (explicit compiler include
because the source omits the header; original source unchanged), plot 0.
That was a packaging/fixture check; the TESS results above are from DAVE v4
and must not be attributed to the newer version.

# Lightkurve 2.6.0 parser cross-check

52 original MAST SPOC native 120s FITS, 26 TICs, 851,311 valid native
cadences read by the actual compiled Android Kotlin parser and unchanged
Lightkurve 2.6.0 reader. All 52 identities, row counts, cadence numbers,
BTJD time, flux and flux errors matched exactly (zero max difference).
The Lightkurve default quality mask retained no additional finite rows in
this finite panel; does not establish equivalence for all FITS or cadences.
In particular, relaxation of QUALITY=0 is not justified by these samples.
No improvement in raw input by substituting the reference reader.
No PRF was exercised; optional upstream oktopus dependency unavailable.

Official source: https://github.com/lightkurve/lightkurve ;
version https://pypi.org/project/lightkurve/2.6.0/ , MIT license included.
Installed tess.py SHA256 796c1018278029a74330dd0682db33b10136b30efaaab00b21afa36ed4534e64;
quality-mask utils.py SHA256 0b63186cc6aac4b3d6dd49ec0bd25aebc3165423d251e64b1fdb897ca27c5794.
Exact resolved Python packages are frozen in requirements.txt; no upstream
Python package is shipped as a mobile dependency.

All original bytes are pinned in all-inputs.tsv; use fetch-fits.py to retrieve
from MAST. The script run-kotlin.sh records the exact Gradle-compiled JVM
classes, local toolchain and classpath used; adapt paths for your checkout.
Run ReplayKt with all-inputs.tsv and an empty cadences directory; then
expanded-compare.py checks each row. Output expanded-kotlin.tsv and
expanded-observed.tsv are the receipts. No derived cadence arrays are committed.

## Frozen Savitzky–Golay arm (new, actual Kotlin engine)
The fixed flatten protocol was recorded before executing; use flatten.py,
then compiled-production FlattenReplayKt with LIGHTKURVE and KOTLIN modes on
all-inputs.tsv. Each B curve is flattened separately and evaluated with the
frozen A-derived candidate; orbital catalog timing not used by detection.
The 78 original numerical outputs exactly matched earlier source-extract
receipts on peak, fit, B state, count and full pass. No missing runs or
changes to the selection/statistic. A+B numerical gates alone do not include
the final catalog exclusion; EB outcome is reported before that exclusion.

| Cohort / modes | Production grouped trend | Upstream Lightkurve flatten |
|---|---:|---:|
| Initial 19 planets, correct raw periods (union) | 8/19 | 8/19 |
| Initial 19 planets, valid fits (union) | 7/19 | 7/19 |
| Initial 19 planets, independent repeat (union) | 4/19 | 4/19 |
| Initial 19 planets, all numeric gates (union) | 3/19 | 3/19 |
| Distinct-target 4-planet comparison, all numeric gates (union) | 0/4 | 1/4 |
| EB controls, full numeric gates | 0/4 | 1/4 |

The new passing known planet is **LHS 3844 b** (short review only,
same blind P=0.4629343193 d, fixed B 45/46→46/46, zero controls).
However the known grazing binary TIC 53847727 now passes the two
morphology vetoes plus repetition numerically at 1.5055593479 d (its
alias). A known-EB catalogue exclusion would still prevent production
promotion, but unknown binaries do not have that guarantee. As specified
in the frozen protocol this is a negative deployment result; do not port
the detrending substitution merely to gain one planet. No FAP or new
planet claim. Weak targets still show no recovery improvement. The entire
cohort has been investigated historically and is not an independent random
survey; the second cohort is disjoint from the initial 20 TICs.

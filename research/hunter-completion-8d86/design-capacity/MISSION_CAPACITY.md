# Mission-wide ceiling of the conservative detector-sector design

Research only; no new light curves, identities, external null adjudications, protected population access, probability activation, or changes to the protocol. This completes the capacity question opened by the exact 233-pair matching in `reference-score-dependence/DETECTOR_DESIGN_RESULT.json`.

## Official public archive evidence

Downloaded and retained two official HTML source snapshots on 2026-12-28 UTC. The [MAST bulk index](https://archive.stsci.edu/tess/bulk_downloads/bulk_downloads_ffi-tp-lc-dv.html) contains exactly 110 distinct non-fast `tesscurl_sector_<label>_lc.sh` links (ordinary sectors 1–109 plus the special 1751). It also contains 112 distinct calibrated FFI labels (1–111 and 1751). These counts were checked independently by an HTML link parser and an attribute regex. They do not imply every product is complete or scientifically compatible. [NASA instrument/data documentation](https://heasarc.gsfc.nasa.gov/docs/tess/data-products.html) identifies 16 spacecraft CCDs, each with four readout channels. NASA's [release notes](https://heasarc.gsfc.nasa.gov/docs/tess/data_release_notes.html) describe special sector 1751 as the dedicated 3I/ATLAS observation interrupting sector 99; its inclusion is deliberately generous, not an ordinary full-sector equivalence assumption.

Under the existing conservative *design illustration* requiring no repeated `(sector,camera,CCD)` instance across complete two-sector A/B units, every unit consumes at least two unique instances. If all 16 CCDs were available in every label, N units require at least 2N instances. Consequently:

| Design universe | Sector labels | Maximum possible complete pairs |
|---|---:|---:|
| Normal native LC index | 109 | 872 |
| All listed native LC labels, including special | 110 | 880 |
| Even all listed calibrated FFI labels | 112 | 896 |
| Already verified reference geometry | 48 ordinary sectors, matching constraints | 233 (exact matching) |

The 880 and 896 ceilings are **upper bounds, not attainable independent control counts**, and the FFI regime is not assumed interchangeable with native photometry. Even pretending each of the 64 readout channels is an individually reusable independent design vertex would only increase the native ceiling to 3,520; those channels are not certified independent, so this is deliberately not adopted. Calibration alone (10,000 complete pairs) would require at least 20,000 distinct CCD-sector instances, i.e. 1,250 sector labels. Calibration plus the 12,000 independent validation units would require at least 2,750 labels if the same rule is enforced across both populations. Repeating the collection across more TICs in the present native archive cannot overcome this specific ceiling.

## Exact design consequences

`check_mission_capacity.py` compares exact integer binomial CDF numerators against alpha=1/40 at p=1/100, independently verified using 60-digit decimal recurrences. The calculations assume **hypothetical independent identical Bernoulli null units**, not any actual verified null population. The one-sided 97.5% zero-event upper confidence limit is `1 - 0.025**(1/n)`. The test's conditional statistical power at true p=.005 is shown solely to explain why an undersized design is not interchangeable with the planned design.

| Ideal independent n | Maximum events compatible with 1% at 97.5% | Zero-event upper bound | Power if true rate is 0.5% |
|---:|---:|---:|---:|
| 233 | None, even zero fails | 1.570743% | 0% |
| 367 | None | 1.000110% | 0% |
| 368 | 0 | 0.997405% | 15.81% |
| 880 | 3 | 0.418313% | 35.88% |
| 10,000 | 80 | 0.036882% | 99.9967% |
| 12,000 | 98 | 0.030736% | 99.9998% |

The 880 upper limit does not rule out a 1% statistical bound in a sufficiently lucky and truly independent smaller experiment, but it rules out obtaining 10,000 or 22,000 units through this nonreuse design. It does not justify reducing the approved sample sizes. The entire mission ceiling is conditional on the strict geometry rule, not a physical limit on statistical independence across different stars on one CCD. Shared detector-sector identifiers are neither proof of perfect dependence nor proof that finer blocks are independent. The prior 9,978-pair score audit found association but no certified null labels or complete terminal maxima.

**Decision for research:** do not spend resources expanding this specific strict nonreuse cohort beyond its demonstrable capacity. The scientifically distinct critical path is an independently validated null generator or a defensible finer-grained dependence model with actual event/terminal scores, explicit common-mode uncertainty and independently adjudicated astronomical controls. No model or replacement protocol has been approved or validated here; protected populations remain sealed. No FAP/FPP/NFPP estimate, no sensitivity change, no production deployment.

## Reproduction

Fetch only the two official HTML URLs above and preserve the original bytes. Run `python check_mission_capacity.py --source-dir <snapshot-directory>` with files `MAST-index.html` and `NASA-data-products.html`. The checker deliberately refuses changes to the historical snapshot SHA (listed in `MISSION_CAPACITY_RESULT.json`). Original bytes retained privately, with no extra archive. The independent parse and exact-vs-decimal verification passed; the reproducible aggregate output SHA-256 is `1dfebb4d2d46939d87f1878616c5691ad83eb2b0af87f52aaadfb4cae95c899c`. Source snapshots are metadata only; no target or protected data were acquired.

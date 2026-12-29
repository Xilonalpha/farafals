# Historical public nominal finite-stamp PRF envelope results (research only)

Exact live run [51804603578](https://github.com/Xilonalpha/farafals/actions/runs/51804603578), job160155431944, commit 8babb05ee9e36e94fdfb62fe720290d634c8435a. Artifact17855888351, 8,786 bytes, archive SHA-256 `ab066239ca3403a5c297fe94c9166e195d9272e4b8677e42bcde3433027dfaaa`. Original manifest SHA-256 `764186f56a7825a274b008e4924496fadada326a6c02334d4aeb0b05013e9d46`. The six unmodified JSON receipts and original SHA manifest have been independently read back: exactly seven unique archive members, CRC and all six receipt SHA/size checks passed. No raw LC or source aliases in this directory; existing public historical source tables/frozen receipt are pinned by the experiment.

The three exact LC metadata/aperture identities passed and all 22 nominal previously selected nearby source rows were evaluated. The actual metadata/geometry JSON preserves LC/header SHA, declared WCS cards and parsed numbers, camera/CCD, sector, exact bit-2 mask and nominal coordinates by ordinal, not an authenticated astronomical identity or propagated astrometric covariance. The model originals are preserved separately in `research/prf-original-custody-20261225/` at 6f66aa437eef45ab784267694734e799d630e4f4. No model or catalogue redownload.

## Conditional numeric observations

Capacity values are ratios to a nominal frozen target-relative dip. The old Gaussian approximation is compared with the maximum sampled **in-stamp** capacity and a deterministic tabulated uncertainty-box perturbation, not an astrophysical exclusion or confidence interval. All physical decisions remain UNRESOLVED. Maxima across the selected neighbouring rows:

| TESS sector | n | archived Gaussian max | 81-plane nominal upper max | illustrative error-box upper max |
|---|---:|---:|---:|---:|
| 20 | 11 | 0.152110230370 | 0.309881075890 | 0.383477708577 |
| 25 | 9 | 0.00193472099953 | 0.126521463346 | 0.171315618968 |
| 17 | 2 | 0.0000872500173256 | 0.0384746587599 | 0.0524244701154 |
| All | 22 | 0.152110230370 | 0.309881075890 | 0.383477708577 |

Across all 22, minimum/median/maximum archived Gaussian capacities were 3.1257770287050764e-23 / 4.8431566738205106e-9 / 0.15211023036982738. Nominal sampled lower ratios 0 / 0.003004800838118153 / 0.06244440785741096; upper ratios 0 / 0.007758845168098395 / 0.3098810758901869. Illustrative box lower ratios 0 / 0.001026670951467234 / 0.048695075692510574; upper ratios 0 / 0.01497274623310614 / 0.38347770857744645. Four finite stamp zeros do not mean zero physical flux. No conditional capacity reached 1, but the calibrated *shape* model yields substantially larger nominal ratios than the old Gaussian proxy, including wings. This is not a new exclusion decision. All 22 intervals satisfy 0 ≤ illustrative lower ≤ nominal lower ≤ nominal upper ≤ illustrative upper < 1 on this prescribed finite model.

One independent source-ordinal sample, sector20 ordinal1 (largest illustrative upper), was recalculated directly from the actual original model FITS bytes without the PRF gate/experiment interpreter: independent FITS image offsets/byte-endianness parse, convex field weights, explicit Python math.fsum over all 81 interleaved phase planes for each of target and neighbour, nominal integer-centered aperture and box fractions. Target/neighbor brightness scale from original public frozen CSV selection (nominal ratio 0.0018814643772112425; depth 0.0007658308817799702). Independently reproduced nominal range [0.04199990280365611, 0.309881075890187] and illustrative box range [0.029882925279872637, 0.38347770857744645], maximum absolute difference 1.1102230246251565e-16 versus returned experimental values. This is one independent arithmetic parity check, not an independent observation.

## Reproduction and limits

The reviewed protocol and code are at `research/prf-nominal-envelope-v1/` in exact live commit above. Use the fixed existing original PRF files and the saved public geometry/mask and fixed source-table roster (no additional provider request). Verify this receipt manifest and every listed member before use. The 81 discrete phase samples, finite 13x13 stamps and illustrative per-pixel uncertainty box do not bound continuous phases, outer wings, saturation, ghosts, source movement/covariance, physical capture fraction, or missing sources. FAP/FPP/NFPP remain unavailable; physical bounds 0/22, all 22 unresolved. No planet discovery, application update, signing or release.

Attribution: official TESS mission calibration data supplied through MAST, funded by NASA's Science Mission Directorate. See [MAST Data Use Policy](https://archive.stsci.edu/publishing/data-use), [TESS FAQ](https://heasarc.gsfc.nasa.gov/docs/tess/faq.html), and [official MAST PRF model notebook](https://spacetelescope.github.io/mast_notebooks/notebooks/TESS/interm_tess_prf_retrieve/interm_tess_prf_retrieve.html). Original calibration data and attribution are in the separate custody directory. No NASA, STScI or MAST endorsement is implied.

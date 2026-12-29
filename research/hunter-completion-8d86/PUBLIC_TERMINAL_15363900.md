# Actual public permanent regression — independent original FITS replay

Executed source: `7c9fc885e05f8b2f53b3b68c20944bd9262d5570`.
[Workflow 52339825259](https://github.com/Xilonalpha/farafals/actions/runs/52339825259), job 161880005428, passed. [Original artifact 18068758099](https://github.com/Xilonalpha/farafals/actions/runs/52339825259/artifacts/18068758099), exact ZIP SHA-256 `ddcd6f75f05e114c78991cdb1cd545d1cda28064e8357da5635b3adeed32c322`.

This is one public permanent regression, using the original S10/S11 TESS FITS and restricted, content-pinned archive responses. It runs the actual Kotlin `HunterSurveyRunner.runResearchCapture`/`runSurvey` on a Robolectric API 36 host and actual JNI implementation, not WorkManager/device execution, not a live unbounded survey, not a certified null. Reopening the complete custody capture made no additional provider calls and preserved identical terminal/manifest bytes. 32 custody files verified. The historical public target is TIC 15363900. The protected cohorts were not accessed.

## Independent reproduction

Extract the original ZIP safely. Set `CUSTODY` to its `terminal-output/custody` directory. From `research/hunter-completion-8d86` in this research tree, with Python 3, NumPy and C compiler:

```
gcc -O2 -fPIC -shared public_fold.c -o public_fold.so -lm
python3 audit_full_receipt.py "$CUSTODY"
python3 audit_raw_replay.py "$CUSTODY"
python3 audit_fixed_b.py "$CUSTODY"
python3 audit_coherent.py "$CUSTODY"
```

The independently implemented circular cumulative-sum statistic verifies all 12,587 global grid scores, 190,037,530 finite windows and four maxima (maximum absolute score difference 1.14e-18; maximum SDE difference 9.77e-15). Prepared A identity is exactly reproduced from the original FITS with 14,833 A + 11,700 B accepted cadences. All 84 original native binary64 words (12 ranks × 7), 24 Kotlin fixed ranks with 153,600 estimable windows, and six coherent A-only frequency maxima with 3,072 estimable templates match. The independent ephemeris-fixed B replay verifies 41 primary B geometry evaluations plus 123 phase controls, 517 covered event opportunities and zero supported, two phase-control hits. These are repeated analyses of the same B light curve and **not** independent trials or FAP evidence. The decision remains `hunter1|A_BELOW_THRESHOLD`.

The terminal family endpoint remains unresolved: linked reviews are not certified scientifically complete/comparable scores, the roster is not the frozen calibration frame, and the complete homogeneous uncensored statistic is not approved. The operational binary endpoint also properly refuses the host build identity (`EXACT_CLEAN_BUILD_REQUIRED`). No false claim of production build provenance. No additional certified independent null unit. FAP/FPP/NFPP remain unavailable. This closes raw FITS numerical reproduction for the exercised lanes on this fixed, restricted case only; not all possible adaptive paths, no statistical calibration, no proof of improved blind sensitivity. Further review, mapping and independent nulls remain necessary before the protected independent evaluation.

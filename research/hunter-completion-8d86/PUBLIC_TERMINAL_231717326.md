# Actual public known-TCE terminal and residual regression

Executed source `fe2673cf12e34c375b8a0b7e0870a54b45ba7f59`, [CI run 52347294161](https://github.com/Xilonalpha/farafals/actions/runs/52347294161), job 161905570142 passed without packaging. [Artifact 18071918422](https://github.com/Xilonalpha/farafals/actions/runs/52347294161/artifacts/18071918422), ZIP SHA-256 `cec3f599f28d527463127e935f89907997e77f823d65b83a046ec22ea2673a32`. Input identity: previously published TIC 231717326 same original S97/S98 observations; 8 frozen historical public TCE headers. No new/protected population accessed. TAP count-matched TOI and confirmed rows both zero, so the existing `KNOWN_HOST_RESIDUALS` campaign is out of scope (confirmed host required); the existing `INDEX_ROSTER` pipeline is exercised instead, without changing its grouping, gates, campaign policy, or statistical thresholds. The restricted two-index fixture is not a live survey. Actual Kotlin runner and JNI operate on Robolectric host; WorkManager on device not tested by this workflow.

## Independent verification

Extract the original archive safely; set CUSTODY to `terminal-output/custody`. In `research/hunter-completion-8d86` from the exact research tree:

```
gcc -O2 -fPIC -shared public_fold.c -o public_fold.so -lm
gcc -O2 -ffp-contract=off -fPIC -shared tie_direct_fold.c -o tie_direct_fold.so -lm
python3 audit_full_receipt.py "$CUSTODY" 231717326
python3 audit_residual_raw.py "$CUSTODY"
```

All 34 custody files independently hash verified (8,639,680 bytes). Original grouped photometry 3,272/3,227 A/B cadences; frozen first A clock masked both without refitting B, retained 3,084/3,011. Actual first search P=2.332500786284376 d, epoch 3937.2907361183115 BTJD, box duration 1.7493755897132819 h; 17/17 held-out supported and 0 phase-control hits. All eight orbital catalogue matches independently reproduced from exact historical headers, including seven fits predating B. Signal is `TCE_REDETECTED`, NOT a new discovery/confirmation. One candidate retained, zero eligible alerts. Pixel downloads unavailable under this deliberately restricted archive fixture; no negative contamination claim. Residual pass returned `A_BELOW_THRESHOLD` (SDE 3.615019094888866). Reopening yielded identical custody without provider calls.

Both standard grids (8,192 periods; 52,072,107 finite template windows), all 168 native binary64 score/geometry words (24 ranks ×7), 3 fixed Kotlin residual ranks/19,200 finite windows and 29 fixed A-clock B checks (116 including phase controls) matched independently. Max absolute grid score error 1.32e-17, max SDE error 2.39e-13. Residual grid has 16 exact tied maximum words. Independent circular prefix sums selected another tied ordinal because of roundoff; separate direct-order evaluation reproduced every tied word exactly and first tie ordinal 287. Do not treat those tied periods as independent discoveries. Same B photometry reused for all B phase checks.

The full terminal family remains unrankable. In particular linked review build identity is absent in this host fixture, field catalogue/TPF evidence unavailable, no independent null labels and no frozen calibration distribution. Prehistory candidate scope verification remains incomplete. The observed `optString` matching JSON null host build is a provenance-check defect, not evidence of a scientific result; it is addressed separately by fail-closed regression. FAP/FPP/NFPP remain unavailable; no calibration unit added. The two grids and selected ranks certify numerical reproduction of this path only, not superiority of hybrid algorithms or independent null calibration.

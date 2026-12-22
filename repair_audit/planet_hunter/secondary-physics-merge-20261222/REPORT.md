# Merge preservation and CI root-cause repair

Branch advanced from ae1a73a to 8d52959b97c5185cfff0594a83b428f15c6addfc
while the independently tested 5459cb3 secondary-physics lot was waiting.
The preliminary tested local merge preserved both histories, first parent
8d52959, second parent 5459cb389cb7d966a6eb90881daba35b31e578cd.
Conflict resolution: HunterSurveyRunner retains the new 3:2 harmonic
reason BOTH_INTERVENING_THIRDS_REPEAT_A_B as well as the new
post-detection associations and unpromoted physical review; the limitation
register preserves both evidence references. No catalog, Room,
cloud backup, locale or database source from 8d52959 is modified by this
merge. Full local test results: 740 tests, 193 suites, zero fail/error/skip.
Debug APK and Android instrumentation compiled. Earlier individual-lot
physics report and original tested APK receipt remain immutable.

## CI findings and corrections

* GitHub engineering replay on current 8d52959, job 157495168279,
  failed to compile its extracted Engine.kt because requireFitsHeap
  was omitted. repair_audit/planet_hunter/replay.py now reuses the already
  tested production-source extractor from replay-unpromoted.py, including
  the actual memory-budget guard, not a bypass. Real WASP-126 pair
  sectors 97/98 now executes locally: period 3.28944019967 d,
  independent B 11/11 supported, all three control phases zero hits;
  known-target catalogue veto intact. This is a known control,
  not a new planet.
* WASP-126 CI job 157495168480 failed the *additional* pinned TIC
  110996418 S46 native-data test. The e049660 test asserted an old,
  scientifically wrong BLS peak 15.799497574532372 d; current actual
  engine on the identical verified MAST FITS (SHA-256
  939adcf57af0bd9b8ca1a1e4adbf5f467e871138d4bf19e74142c8d0e32072f0)
  and identical 15,617 chronological cadences produces 7.889334449201864 d.
  Reproduced old and new exact numerical code. Neither is the verified
  official TCE period 1.8555546999 d. Keep precise current peak,
  epoch, depth, SDE, row count and time-identity assertions; explicitly
  preserve the negative scientific result, not label it a recovery.
  No search threshold or engine changed by this test correction.
  Actual targeted Gradle test passed with the real pinned file.
* ae1a73a Android real-FITS API30 job 157463639694: TLS
  SSLHandshakeException/CertificateException/CertPathValidatorException
  during official MAST index retrieval; API35 job 157463640253:
  UnknownHostException/GaiException causing waiting/timeout. API36
  passed. Do not bypass certificates or disable the acceptance tests.
  These exact runs are evidence of unavailable network, not an
  established science-engine regression.
* 8d52959 International catalog job 157495168907 failed SIMBAD timeouts,
  HTTP404 and Exoplanet.eu RESPONSE_IllegalArgumentException. This
  separate catalogue scope is not modified here; the latter error needs
  independent investigation by the user-managed catalog workstream.

Causal ablation on the pinned original TIC S46 data: historical rows SHA
2ddd2ff1b9d1965dea4b96fcfd3a2903999bca59f3db4e6f3cd21c6af7884abb;
current native rows SHA
4f7cb5c145b12a3f7f2ca1c8db3c0f0da61a982c8590de97bcb8423f546af5bf.
Feeding old detrended rows into the current BLS reproduces the old
15.799497574532372-day maximum exactly. In an isolated research copy,
changing *only* the native exact centered median to the existing
legacy sampled median (512 samples) also reproduces the historical
row digest and period/epoch/depth/SDE exactly. Therefore this CI
fixture mismatch is caused by the intentional native median audit
correction, not a new loss of timestamps or a catalogue period injected
in BLS. The current wrong 7.889d peak remains a scientific miss, not
evidence of increased sensitivity. No production detrending reverted.

The three engineering workflow stages were executed locally:
known WASP126 live-MAST control, frozen review-coverage exact receipts,
and final sensitivity frozen panel. All passed with Kotlin 2.2.21.
Separate rerun with the CI-pinned Kotlin 2.0.21 is retained when complete.

While that merge was compiling, integration-rc123 advanced again to
1e7a710f1b9d38b1216effc6dfd0ed2865beadd6 (Astropy BLS JNI, audit intake).
The final merge is based on 1e7a710 (including 8d52959) and preserves
5459cb3 as the second parent. The second reconciliation merged cleanly.
The native Astropy JNI source, four native libraries, licenses, runner
integration, Room 13, TOI/caches and all catalog changes remain
byte-identical to the latest branch. Only the Hunter review, CI harness
repairs and audit receipts are new relative to the latest branch.

Exact engineering workflow compiler Kotlin 2.0.21 was also executed
locally after the extraction correction: known-target replay, two
frozen review-coverage reports byte-identical to their archived
receipts, and final sensitivity regression all passed. This is a
successful local execution of all three workflow steps, not a claim
that GitHub's subsequent CI has already passed.

Final combined Gradle build against 1e7a710: 740/740 JVM cases, 193
suites, no failures/errors/skips; Android instrumentation compilation
and assembly pass. The separate pinned TIC S46 real-FITS JUnit
test passed with the unchanged production numerical engine, and all
three engineering workflow stages passed using CI's exact Kotlin
2.0.21. Android instrumented tests not executed locally. Debug APK
v2 signature and ZIP integrity verified, four packaged Astropy JNI
libraries byte-identical to latest Astra source; no release signing
or publication. SHA-256 f2b41fa8c95edc9c55ac6567204e5f9d93ba42fa15296064b0bf9c15ac9f0477.

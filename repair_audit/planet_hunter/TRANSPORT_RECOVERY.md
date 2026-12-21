# Hunter transport recovery (integration-rc123)

The physical handset reported NETWORK after 1,475,981 of 2,561,010 bytes
for the first MAST index. The old diagnostic collapsed I/O exceptions; the
exact historical exception is not recoverable from that code or counter.
The new diagnostic preserves the exception class chain, source product and
byte counters, without recording server messages, credentials or URLs.

* Same official STScI MAST, TESS and NASA sources and same FITS/astronomy
  algorithms. Redirect validation and TLS trust are unchanged.
* The app stages data in private bounded files. An interrupted representation
  with a strong ETag and known length can be resumed with Range and If-Range.
  It accepts 206 only when the offset, total, remaining length and strong ETag
  agree. The saved prefix is also checked against a byte count and stream SHA-256. It restarts rather than appending on a full 200, incompatible 206,
  expired range, or absent/weak validator. Data travels in identity encoding.
  No stale byte prefix or truncated file bypasses FITS/index validation.
* Connect/read/whole-call timeouts: 15/30/90 seconds. Up to three in-process
  retries with minimum delays of 1, 2 and 4 seconds. A valid Retry-After is
  persisted per origin and is not shortened to 60 seconds. A cancellable
  delay rechecks the deadline; it does not enqueue a new job on its own.
  WorkManager keeps the manual session
  and resumes after the connectivity/storage constraints are satisfied
  (exponential backoff, 15-second base). STOP still cancels the active token.
* The validated index cache is private to the app (six known sectors),
  persists across restart, expires after 24 hours, verifies byte length and
  SHA-256, and is parsed again before reuse. An operational cache is not a
  new observation or signature; normal archive provenance is preserved.
* The tests break an actual HTTP connection midway on the local protocol
  peer, reject bad ranges, test persistent checkpoints and corruption, and
  distinguish a new representation from a resumable partial. Test bytes in
  the protocol peer are just transport fixtures, not astronomical inputs.
* Standalone live replay: run from the project root using
  `python3 repair_audit/planet_hunter/replay-transport-recovery.py --classpath "$DEPS"`.
  Use Kotlin 2.0.21, OkHttp 4.12.0, Okio JVM 3.6.0 and kotlinx-coroutines-core-jvm
  on the classpath. The test cancels the actual STScI call halfway, requires
  a nonzero genuine resume offset, compares the result with a fresh full
  independent GET, reopens the cache, then parses and analyzes a real SPOC
  FITS product. It never submits or announces a candidate.
* The dedicated Android acceptance test uses a physical screen tap on the
  emulator, cancels the actual MAST call mid-body, requires recovery in the
  same session before verifying real FITS and then uses the STOP button.
  Android emulator results and physical handset results must be reported
  separately. A client-initiated test cut does not identify the user's earlier
  network fault or substitute for measuring a full handset outage.

HTTP semantics: [RFC 9110 §14](https://www.rfc-editor.org/rfc/rfc9110.html#section-14).
Android retry and network constraints: [WorkManager documentation](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work).

## File delivery and recovery validation

Autonomous Hunter LC FITS products are consumed as private owned files.
Transport hashes every received byte, including the revalidated prefix, and
compares that digest with a bounded reread of the finished private file.
After the parser finishes or is cancelled, the owned file is removed; an
abandoned delivery from a crash is reclaimable on a later transfer in the
single Hunter process. The parser reads through one reusable **65,616-byte
window**, instead of retaining a second program-wide FITS byte array.
Photometric result arrays remain in memory. The existing 18 MiB autonomous
input bound, cadence checks, checksums when present, and BLS thresholds were
not relaxed. Other FITS paths and smaller index/metadata responses may still
materialize bytes.

Fresh metadata uses a unique sibling temp file, file fsync and atomic move.
Metadata binds the strong ETag, final length, durable prefix length and prefix
SHA-256. Same-length local changes before resume trigger a clean restart.
An abrupt kill before a durable prefix snapshot can require redownload;
no directory-fsync/power-loss, multi-process or handset validation is claimed.
The retained partial pool of six stays an engineering disk policy, not a
science or candidate limit. Local digests verify consistency of received data;
they are not provider signatures.

JVM replay on official STScI data: an intentional actual socket cancel at
1,479,885 received bytes produced `StreamResetException`; strong-ETag Range
was accepted from the verified offset 1,479,885. The complete 2,561,010-byte
index matched a separate full download byte-for-byte, parsed 13,000 products,
and reopened through the validated cache. The selected TIC 25078523, sector
97 LC FITS was 3,962,880 bytes (SHA-256
`3eb36ae1907d28aa9546de399e40fd832683158c52e019c3dae51a4c8b1f32d7`).
It had 39,335 table rows, 29,467 accepted photometric rows, and 3,264
detrended/aggregated rows. All accepted FITS fields agreed bit-for-bit with
the old byte-array entry point. BLS did **not** flag a significant transit
on this run. A separate `--file-only` check on the pinned public TIC
150428135 sector 3 FITS also had exact file/array parity; its BLS flag is
an engineering result, not a discovery. Neither check ran on Android.

Physical handset interruption and process death with the screen off remain
Android acceptance checks. See [RFC 9110 Retry-After](https://www.rfc-editor.org/rfc/rfc9110.html#section-10.2.3)
and [TESS data products](https://heasarc.gsfc.nasa.gov/docs/tess/documentation.html).

Integrated app build on JDK 21, Gradle 8.11.1 and SDK 36:
`testDebugUnitTest`, `assembleDebug` and `compileDebugAndroidTestKotlin`
succeeded. **600 JVM tests, 0 failures, 0 errors, 0 skipped**, including 13
transport, 8 FITS provenance, and 7 BLS checkpoint tests. 14 Python release
checks also passed. Local debug APK SHA-256
`38204f346dde1cadf2844206929b95452e50ca6c435321872313c3f7a580b40c`
(`com.syntesys.debug`, minSdk 30, targetSdk 36). Android instrumentation was
compiled, not executed. This is not a release or a signed production AAB.

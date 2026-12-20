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
  agree. It restarts rather than appending on a full 200, incompatible 206,
  expired range, or absent/weak validator. Data travels in identity encoding.
  No stale byte prefix or truncated file bypasses FITS/index validation.
* Connect/read/whole-call timeouts: 15/30/90 seconds. Up to three in-process
  retries with minimum delays of 1, 2 and 4 seconds; additional bounded
  delay uses Retry-After when supplied. WorkManager keeps the manual session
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

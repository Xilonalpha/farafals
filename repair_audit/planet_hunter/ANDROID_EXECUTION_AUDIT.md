# Planet Hunter: Android execution and evidence

This changes dispatch and checkpointing, not the FITS parser, detrending, BLS,
fixed ephemeris check or NASA catalog veto.

* A visible **Start now** action reserves a persistent manual token and starts a
  non-exported `dataSync` foreground service. If Android refuses it, the same
  token is offered to WorkManager. Legacy work is reconciled instead of silently
  retaining a pre-upgrade `KEEP` request with obsolete constraints.
* No battery-not-low requirement or whole-session six-minute/two-target quota.
  The foreground runner continues across eligible targets. WorkManager processes
  renewable bounded slices and checks the limit between targets. During a
  process interruption, the newest completed target cursor remains durable.
* The UI separates actual WorkManager state from foreground execution, labels
  unknown queue reasons as unknown, and reports the active TIC and bytes read
  (no invented total), source, typed diagnostic and HTTP code when known.
* STOP invalidates the run token, requests cancellation of its network calls and
  scheduled continuation, and retains finished evidence. A Kotlin calculation
  already inside the unchanged engine may finish unwinding; it cannot commit a
  new target or alert after STOP. The separate periodic preference is unchanged.
* Explicit network/storage limits, bounded reads, and low-memory checks still
  apply. The system can suspend work or stop a foreground service. Android 15+
  applies a `dataSync` time allowance; the timeout handler checkpoints and switches
  to scheduled recovery. Android 16 may also limit WorkManager execution. No
  claim of nonstop execution under a force stop or operating-system restriction.

## Reproducible acceptance

The general Android workflows build and test Android 11–16. The dedicated
**Hunter real FITS on Android** workflow uses emulators on APIs 30, 35 and 36:
actual UI taps trigger the production runner, which must download and verify
an official SPOC FITS before a separate STOP tap. A passed build or a skipped
test is not accepted: the workflow requires both live proof markers. Artifacts
contain the tested commit, actual API, start latency, TIC, sector, verified
filename, SHA-256, bytes and raw/retained cadence counts. No local FITS fixture,
artificial discovery, or mocked production response is used.

The separate MAST engineering replay validates the production scientific
calculations on known real WASP-126 b observations. That replay is not evidence
that the Android service started. An emulator result is not a physical handset
result. Nothing here publishes to Google Play.

Platform documentation:
- [Long-running workers and Android 16 quota](https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/long-running)
- [Foreground-service timeouts](https://developer.android.com/develop/background-work/services/fgs/timeout)
- [Observe WorkManager progress and stop reasons](https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/observe)

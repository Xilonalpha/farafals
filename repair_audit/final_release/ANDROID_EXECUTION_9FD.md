# Android API 35 local execution attempt

Baseline exact commit: `9fd85db582500d2904152ad3785cd404a2fa2d63`.
Official emulator 37.4.4.0 build 17187113 and Google APIs x86_64 API 35
system image revision 9 were fetched from the official Android SDK repository
and checked against its reported SHA-1 (emulator
`632639d71ab7f72fd5c4a25c8c1a91371e3027f9`; image
`0103e6dab21290c4b9d16550a3ce99476f884eef`). This verifies obtained
SDK inputs, not application behavior.

- The executor had no `/dev/kvm`; `emulator -accel-check` reported that
  virtualization extensions required by KVM were unavailable.
- The initial `-accel off` launch was rejected by the emulator as
  unsupported; it identified its opt-in software TCG diagnostic.
- On a disposable AVD at 360×800, the explicit TCG diagnostic with a
  software renderer initialized the emulator but did not produce Android's
  `sys.boot_completed=1` within the six-minute deadline (exit 124).
  It printed unsupported AVX and F16C flags; the log does not establish
  them as the cause. The process and its own scratch AVD were removed.
- The Android runner performed **zero instrumented routes** and generated
  **zero screenshots**. JVM/Room tests, packaging and static checks do not
  replace this missing evidence. The required API 30–36 and visual
  configurations are unchanged. Use the existing KVM-enabled CI matrix or
  an actual Android device to continue runtime validation.

The public baseline CI listing had all nine expected workflows, 59 named
jobs and no passing job at the check. The separate pinned-attempt audit hit
an unauthenticated GitHub REST rate limit (HTTP 403, remaining 0) and
correctly did not certify the gate. That limit on reading API results is
not evidence about why GitHub scheduled the jobs in a queue.

The baseline built both the debug app and Android test APK successfully,
without executing either on the emulator. SHA-256:
- app debug: `731ac4f20d8aa8ea85843a91dfa6b1bd68794c47393fcc76ecab2ccc3a1d6f74`
- instrumentation APK: `55f103e63fcbc3fbf18da6dcdf9b81b1167ea670f104f517cc76e8856b128841`

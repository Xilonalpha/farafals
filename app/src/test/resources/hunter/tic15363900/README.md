Immutable real Android 15 (API 35) regression evidence, not a synthetic target or a calibration null.
Source commit 7a1dad9a6c8437bca33b61371b2abea6af2f786c.
GitHub Actions run 51117894246, job 157855389393, artifact 17573342986.
Artifact sha256 5ef5e96242c5eed49ca4e6fd82cca0c70d35cf96ed53c6c1bc4cdcbc65999618.
Outcome JSON sha256 d4a5004b7f926863cb3c1f43457fbb2f9f5a3246e5f18fcb9b65bf883c6989f2.
The live selection was autonomous, from the SOUTH_9_12 roster (11,278 seed TICs;
catalogue preflight required separately). This is one target, two real FITS,
26,533 accepted cadences, 6,884 complete first-pass period grid points.
No candidate was promoted; the retained evidence explicitly states
that it is NOT a complete calibration endpoint, null adjudication was not
performed, and local FAP is unavailable. The fixed artifact is tested
offline for integrity/semantics; the live workflow independently continues
the blind scan and does not hard-code this TIC or its orbital parameters.

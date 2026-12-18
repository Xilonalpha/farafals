# Data provenance review | 18 December 2026

Run `python3 repair_audit/source_inventory.py > inventory.json` at the repository root. The index covers 233 Kotlin production files, including 29 under ui/screens, 21 under ui/components and 40 under engine. Each record contains the relative path, digest, named functions and lines to inspect. A file can contain multiple views. Tags are lexical leads, including comments and constants. A clean record does not certify correctness.

## Paths checked manually

| Surface | Inputs and interpretation |
|---|---|
| Deep Hunt • single events | UnvettedHuntRepository provides fixed cases. Manual inversions retain their origin across additional inputs and refreshes. Neither is evidence of new TESS data. |
| Deep Hunt • TTV and follow-up | Timing lists and classifications are embedded examples. Historical ages were removed from the display. Follow-up text is static. |
| Deep Hunt • TSM | Local examples, user scenarios and two remote queries are separate. A failed remote query returns no ranking. Refresh honors the selected source. |
| Deep Hunt • survey | TessArchiveSurveyRepository queries the TOI table. Photon-limited SNR is conditional. The count tracks catalog selections. No new transit detections or non-TOI search are implied. |
| Exoplanets and XILON | Embedded rows and presets are labeled. Only an actual query or FITS analysis supplies new data. |
| Advanced discovery | AdvancedDiscoveryRepository supplies reference cases for Gaia dilution, stellar scaling, JWST models, technosignatures, tidal heating, magnetic shielding and sky predictions. The live FITS harmonic analysis is separate. |
| Astrobiology and space weather | Reference mission cards are disconnected. The NASA catalog query and NOAA measurements have separate paths. |
| Photometry | The WASP-12 b curve is generated mathematically. Its synthetic time scale and report restrictions must be retained. |
| Terra | Static reference feeds are separated from API entries using isLiveApi. Pressure, drift and rebound outputs are models. |

ReviewPhysicsTest uses solar reference values, two-body scaling and a closed-form alias sequence. These are regression fixtures. They do not measure completeness or confer external scientific review.

## Statistical boundary

[Control protocol](residual_replay/fap_protocol.md). The production control archive from run 50363973322 contains 20 unreviewed targets, 64,047 grouped residuals and 22 searches. No independently certified null target was supplied. The Gaussian approximation for an explicitly specified trial count in laboratory photometry is separate from survey calibration. The agency report identifies the calibrated BLS FAP as unavailable. See [False Alarms Revealed in a Planet Search of TESS Light Curves](https://arxiv.org/abs/2301.01900) for background on TESS searches. Do not transfer a rate from another pipeline.

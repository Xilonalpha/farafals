# Roman mission integration: commissioning receipt and preview

Scope: Roman WFI/CGI commissioning archive access and an independent ground-based
microlensing model benchmark. **No Roman planetary candidate is produced.**

## Official sources and separation

* [STScI/MAST archive release](https://archive.stsci.edu/blog/2026/12-Dec/roman-release.html):
  public Roman commissioning data opened December 8, 2026. A flight file can be
  real without being appropriate for time-series or planet analysis.
* [Roman WFI archive](https://archive.stsci.edu/missions-and-data/roman/) and
  [Roman data FAQ](https://roman-docs.stsci.edu/roman-news-hub/roman-data-access-faq):
  use typed WFI metadata, not generic TESS FITS models. First science releases must
  be verified individually rather than inferred from the commissioning schedule.
* [Roman CGI format](https://roman-docs.ipac.caltech.edu/data-handbook/coronagraph-instrument-data/roman-coronagraph-data-format-and-access)
  and [NASA/JPL starlight-suppression demonstration](https://www.jpl.nasa.gov/news/nasas-roman-successfully-masks-glare-of-nearby-star-beta-carinae/):
  Level 2b is an instrument data product, not a discovery. Do not equate measured
  starlight suppression with angular sensitivity or planet contrast.

## Verified paths

| Path | Inputs and validation | What it does not do |
|---|---|---|
| XILON → Roman → WFI program 1008 | Dedicated STScI POST; validates schema, requested page, program and instrument. Last metadata page cache stores original UTC and digest, not a synthetic response. CSV/JSON/PDF receipts clearly distinguish metadata checksum and product checksum. | Not a global Roman catalogue or a photometry pipeline. Some response fields (e.g. observation time scale) are absent; never replace them with retrieval UTC. |
| WFI product | One listed public L4 segmentation map `r01008_p_v01001001001001_082m68x58y32_f213_segm.asdf`, 3,194,729 bytes, SHA-256 `95d61fef211cb4b2939f4607197fe1c512550100f43bf26edc20b99fb20bcb2e`. Only exact matching archive listing and allowed storage origin. | No generic multi-GB download, no ASDF scientific pixel inference. Partial bytes never exported. Restart/resume is user-initiated; no background survey agent. |
| CGI image | One public `cgi_0116302001001001001_20261113t0100303_l2b.fits`, 10,725,120 bytes, SHA-256 `4c53a81513f93b123277c70a99edb919e8fd8222345770429af9f46f95e9eb78`. Program 1163 commissioning PSF reference: SCI at HDU 1, 1024 × 1024, BITPIX −32, unit photoelectron. Readout from filename separately sourced as UTC, not exposure midpoint. | Preview is bounded block-average, percentile 1–99 grayscale, in detector pixels only. No WCS claim, PSF subtraction/fitting, point-source inference, contrast curve or inter-epoch planet claim. |
| Point-source point-lens (PSPL) | Ground OGLE-IV photometry; actual weighted Kotlin fit for calibrated relative total flux, with non-negative blended flux. Emits reproducible chi-square fit and residuals. | Not an operational sky scan, covariance, finite-source, binary-lens, annual-parallax or FAP engine. |
| Roman transit, multiplanet and rogue modes | Scientific mode fails closed: no verified input series in this build. Existing TESS workflows are unchanged. | No unfounded FAP, host exclusion, discovery, cross-survey associations, notifications or automation. |

The WFI product route accepts only exact signed redirect host/path from the official
MAST retrieval endpoint, no second redirect, and no ephemeral URL persisted in
the product or export. The WFI Range branch uses a pinned strong ETag, exact 206
Content-Range and expected length, and final whole-file SHA-256; a valid 200
restarts. The content-addressed completed file is rehashed before use. CGI
uses the separate pinned retrieval path and a bounded FITS image parser that
passes only the exact published calibration example.

## Repeatable observational benchmark

Official [OGLE-2015-BLG-0001 record](https://ogle.astrouw.edu.pl/ogle4/ews/2015/blg-0001.html)
and [raw published DIA photometry](https://www.astrouw.edu.pl/ogle/ogle4/ews/2015/blg-0001/phot.dat).
5025 rows; SHA-256 `f9c6e1ca91e0f16b2e00240d01410916f93f8b13e549dad4a111a6c3b5ee9186`.
Dates are Hel.JD as published. Relative flux zero point 18 mag is arbitrary;
magnitude errors are propagated to first order. Fit uses a bounded search
and weighted analytic source and background fluxes; the survey ephemeris is
used for comparison only. OGLE reports t_E = 71.084 d, t_0 = 2457082.428 HJD
and u0 = 0.338. SINTESYS recovers t_E = 70.6954 d, t_0 = 2457082.5907 HJD,
u0 = 0.34007 with χ² 21967.37 against 551532.14 for a constant.
High reduced χ² is a warning against interpreting the fit as a noise model or
computing uncertainty from that χ². Before-event control (3383 measured rows)
improves χ² by about 63, versus about 529565 for the full event. Constructed
constant-flux and malformed FITS tests are explicitly synthetic and separate.

A short Einstein crossing time is a triage indicator and cannot resolve mass,
relative distance and proper motion or exclude a wide host. See
[Mróz et al. 2020, OGLE-2016-BLG-1928](https://doi.org/10.3847/2041-8213/abbfad);
that published ultrashort event required finite-source analysis. SINTESYS
does not certify such a classification, nor claim a confirmed rogue planet.

The CI workflow runs the Kotlin regressions, keeps JSON and residual CSV,
and retrieves the exact CGI example independently. These verifications do
not replace physical Android, visual accessibility, full independent
scientific audit, signing, or Google Play requirements.

## Development validation

Seven JVM tests passed (constructed FITS bounds and scaling, two real archive
metadata records plus negative cases, metadata cache tamper rejection and receipts).
The exact Kotlin transport queried live MAST WFI metadata and resumed the verified
ASDF from a seeded 123,456-byte prefix over a real HTTP 206 response, rehashed
the 3,194,729-byte file, then verified the same file from the local cache.
This is a resume interoperability test, not a physical-phone network-loss test.
The exact Kotlin CGI transport decoded the real pinned file: 1,047,395 finite
pixels out of 1,048,576, with the remaining values not treated as source detections.
Translation resource parity is checked statically; emulator and physical-device
appearance still need to be verified separately.

Release blockers carried from 2568308: the Hunter migration test now writes its
fixture in target-app preferences; the release signing configuration is attached
only when all four existing signing inputs are provided. No key is supplied.
Both repairs still require fresh workflow results. The separate API 30 live FITS
timeout is not considered fixed; the script now prints coarse acceptance phases
on failure without changing any required check.

## CGI offline reuse

The same public CGI commissioning reference is stored as one app-private file.
On reuse, the byte length, pinned SHA-256, FITS shape, BITPIX, and unit are
checked again. A verified cached copy keeps its original retrieval UTC and
exports as CACHE, never LIVE. An incomplete or changed copy is not displayed;
the next request attempts retrieval from official MAST. The completed cache
replaces its predecessor atomically. A cache-write failure does not invalidate
a verified live preview. The pinned real CGI regression checks both the exact
offline copy (network callback forbidden) and rejection after corrupting one byte.
This is not a Roman science-survey or operational planet detection mode, and
does not establish Android on-device interoperability or CGI partial-Range support.

### Public commissioning time-series metadata and pagination audit

The [STScI high-cadence dataset guide](https://roman-docs.stsci.edu/roman-news-hub/roman-commissioning-datasets/high-cadence-time-series-datasets)
lists public repeated WFI exposures: J (Galactic Bulge, PID 1054), K (ecliptic,
1083), L (M13, 1055), M (LMC, 1018). Program selection now accepts a positive
32-bit program ID rather than forcing 1008. A program query is **not** a
dataset filter: the guide's visit lists distinguish exposures belonging to
each dataset, particularly where a program is shared. These public high-cadence
images do not establish that SINTESYS has calibrated per-star light curves or
a validated Roman transit/microlensing detector. WFI variability and source
extraction require independent photometry, timing, masks, calibration, and
injection/recovery appropriate to the individual datasets.

Actual public MAST POST results (21 Dec 2026 UTC, limited to ten rows per
query): program 1054 returned 58,566 total metadata rows, 1083 returned 8,999,
1055 returned 41,659, and 1018 returned 84,065. The M13 program at offset
20,010 returned 10 rows (first ArchiveFileID 11248436). The exact result is
pinned for regression as
`app/src/test/resources/roman/roman-wfi-program-1055-offset20010.json`,
SHA-256 `da336d21b357e51f56bd99519c61e965b611a7fd91fa128b7070680c3a23e919`.
Counts are archive metadata rows, not independent exposures or analyzed
observations. The Android offset 20,000 cutoff was therefore excluding real
retrievable rows and has been removed. Ten rows remain a UI page size;
the next page advances by returned count, not requested size. A known positive
remaining count with zero rows is a rejected response. Pages do not represent
a transactionally frozen census of a changing live archive.

### Point-lens sample cap

The ground-photometry benchmark no longer rejects a series solely for
exceeding 10,000 rows. It retains all samples in the weighted calculations
and checks cancellation within each pass. Already ordered inputs are not
copied; unordered inputs are sorted once. Per-candidate scratch memory is
constant, at the cost of recomputing magnifications on each pass. The
fixed-grid plus local refinement is still a heuristic, not exhaustive
optimization; it is not an autonomous Roman detector. No durable restart or
file-backed source reader is introduced for this synchronous benchmark.
The real OGLE baseline and the separately labeled 12,001-row synthetic
recovery and invalid-tail/cancellation controls are required in the replay.

### Restartable PSPL benchmark

The standalone point-lens fitter can take a private checkpoint file. After each
16-candidate coarse batch and each complete refinement iteration it atomically
commits the cursor and incumbent fit. It binds the state to the sorted three
columns, timescale bounds, algorithm marker and runtime. A changed input,
different runtime or damaged state triggers a fresh fit. At most the in-flight
batch is repeated. The replay exercises interrupted and uninterrupted runs of
the same OGLE input and a separate synthetic mutation/corruption test. This is
a restartable fitting primitive and benchmark, not a Roman photometry pipeline
or an Android background detector.

For the CLI replay, set `ROMAN_PSPL_CHECKPOINT=/private/path/ogle.state`
to persist the main fit across process stops. Use a dedicated file (one writer)
outside source and report paths; re-run with exactly the same observations and
runtime. This option does not bypass the independent regression controls.

The required OGLE replay retrieves either the direct photometry file or the
official event tarball linked by the [OGLE event page](https://ogle.astrouw.edu.pl/ogle4/ews/2015/blg-0001.html).
The two serve as delivery alternatives only: the extracted photometry must
match the same pinned SHA-256 before the fitter runs. Archive members are
read without extracting to a path. CI records the actual official
representation URL and the exact photometry digest in `ogle-source.json`;
failure of both representations is a failure, not a synthetic substitute.

Use the optional Linux fresh-JVM regression to verify a genuine process stop:

```sh
python3 repair_audit/roman/prove-ogle-process-restart.py roman.jar ogle.dat roman-process-evidence
```

It checks the pinned public input, sends SIGKILL only to its own test JVM
after a partial durable checkpoint, then compares a new resumed JVM with
an uninterrupted one. Fit fields (excluding run UTC) and the residual CSV
must match exactly. This is a ground OGLE benchmark, not Roman flight science.

The checked [observed receipt](evidence/ogle-process-restart-2026-12-21.json)
uses 5,025 official OGLE rows. A process stopped after 16 coarse candidates;
fresh-JVM restart and uninterrupted fit yielded the same scientific fields
and exact residual file. The receipt excludes the raw photometry; recover it
from the official SHA-verified source.

### Independent CGI commissioning detector-plane verification

The official [CGI calibration-level description](https://roman-docs.ipac.caltech.edu/data-handbook/coronagraph-instrument-data/roman-coronagraph-data-format-and-access)
distinguishes L2b detector calibration from L3 sky calibration and L4
PSF processing. The pinned real CGI L2b image has one ERR layer named
`combined_error` in photoelectrons, unsigned DQ codes recovered with
FITS `BZERO=32768`, and one finite 1,024-entry BIAS vector. Independent
Python and Kotlin checks count 1,047,395 finite SCI pixels, 1,048,576
positive finite ERR cells, and 1,181 nonzero DQ cells. On this exact
frame the nonzero codes coincide with nonfinite SCI, not a universal
rule or a statement about the meanings of bits. Nothing here measures
on-sky PSF, contrast, uncertainty on calibrated astrophysical flux, or
detections. The independent command is:

```sh
python3 repair_audit/roman/audit-cgi-auxiliary.py official-pinned-cgi.fits
```

See the [independent observed receipt](evidence/cgi-l2b-auxiliary-2026-12-21.json).

A second true Level 2b frame was selected **before decoding** by reference
metadata: official MAST CGI Search programme 1163, the next detector readout
with exactly the same listed optical element, PSF-reference flag and
HOWFSC flag. This is a matched detector control, not an independent visit
or statistically independent astrophysical exposure. Use the same command
as above with `--matched-frame` and the distinct, pinned official FITS
identified in [the paired receipt](evidence/cgi-l2b-matched-frame-2026-12-21.json).
The per-pixel DQ mask changes between the readouts. Reusing the first image's
mask on the second would admit some newly flagged pixels. Two adjacent
products cannot calibrate contrast, a point-source detector, or false alarms.

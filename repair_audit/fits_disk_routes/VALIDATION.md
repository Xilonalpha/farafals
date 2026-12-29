# FITS disk routes and scientific comparability
Baseline: integration-rc123, 805b6697827db92a83327a3a3f4a791e3cba62c5.

## Binary and catalogue routes
- TESS RAW/BLS (manual, secondary sectors, WASP-12 reference): stream the received body into a private file, validate HTTP framing, full length and complete FITS blocks, then compare the running network digest to a second verification from disk. File-backed parser keeps its FITS identity, unit, time and quality gates. Interrupted manual transfers are removed, rather than marked complete.
- Autonomous Hunter LC: the existing Range/strong-ETag, atomic publication, prefix integrity, and complete SHA-256 guards remain. A dynamic free-disk reserve applies before starting and while writing. The old 18 MiB transfer cutoff is removed on both LC routes. Signed-Int FITS offsets remain a structural reader boundary; the current array-consuming analysis has a conservative heap budget and the autonomous campaign still has its cadence/row eligibility gates. A file that parses is not by itself a completed campaign analysis.
- TESS TPF vetting: file staging precedes the existing incremental strict SPOC reader. Same image/event math, source URI, and source digest only when complete file parsing supplies validated rows. No supported aperture or statistical criterion was broadened.
- Local SAF FITS import: production UI streams into private temporary storage; parser reads buffered files and retains existing image/capacity protections. Decoded pixels are still held for the image algorithms; the existing 32 MiB import guard remains. In-memory overloads retained for compatibility and parity tests.
- Roman pinned CGI FITS: product streams to its verified private cache. SCI/ERR/DQ/BIAS use bounded reads instead of loading the FITS payload. Pinned size/hash and display limits retained. This is commissioning, not a discovery. Roman WFI segmentation ASDF, NASA SPOC DVR XML and JPEG HiPS cutouts are not FITS.
- The 12,000,000-byte cutoff was Exoplanet.eu CSV, not a FITS cap. Real Vetting now stages it privately on disk and scans records incrementally, returning the same positional matches. Pagination/journals for other services were not changed. Bulk transfer is not a persistent restart/resume implementation.

## Executed independent evidence
- Kotlin/JVM, exact manual TESS/transport implementation: 32 focused tests passed, including a mixed I/O fixture with an artificial IMAGE HDU and unmodified TESS photometry (>18 MiB), rejected encoding, truncated and partial HTTP delivery, and disk reserve rejection before writing. Synthetic fixture is not an observation.
- Actual unmodified MAST FITS:
  - [TESS S97 TIC 30110465](https://mast.stsci.edu/api/v0.1/Download/file/?uri=mast:TESS/product/tess2025258001959-s0097-0000000030110465-0294-a_fast-lc.fits): 23,630,400 bytes; sha256 `24a8fe50bdbcd70fdb146179d8256032ee11892dbb30fbde893b04b22feb5f84`; 236,011 rows, 194,955 accepted (20 s, PDCSAP electrons/s, TDB converted to BTJD). Successful under 256 MiB JVM heap; the conservative decoder guard refused that replay under 128 MiB. This is not a handset measurement or science detection.
  - [TESS S46 TIC 110996418 TPF](https://mast.stsci.edu/api/v0.1/Download/file/?uri=mast:TESS/product/tess2021336043614-s0046-0000000110996418-0217-s_tp.fits): 47,877,120 bytes; sha256 `6bdd37587fdc9715ff595b01dd693563b0bea3fc327077bb3c73a08c0f9c7ae4`; 19,542 table rows, 15,617 usable; old reader and new file-stage entry point match exactly. At the specified fixed ephemeris/duration verdict was INSUFFICIENT despite 11 event windows. There is no confirmation claim. Raw bytes came from MAST; the host transport replay served those exact bytes via an OkHttp test adapter.
  - [Pinned Roman CGI](https://mast.stsci.edu/search/roman_cgi/api/v0.1/retrieve_product?product_name=cgi_0116302001001001001_20261113t0100303_l2b.fits): 10,725,120 bytes; sha256 `4c53a81513f93b123277c70a99edb919e8fd8222345770429af9f46f95e9eb78`; disk/byte paths match all 1,048,576 SCI pixels, metadata and ERR/DQ/BIAS audit. 1,047,395 finite SCI counts; LIVE→CACHE; 3 focused JVM tests including corruption recovery.
- Local FITS: 2 JVM tests (scaled pixels/BLANK parity and truncated/oversize behavior).
- Bulk CSV: 8 JVM tests under 32 MiB Java heap; late match retained beyond 12 MB, invalid UTF‑8, incomplete HTTP and cancellation rejected. Actual Exoplanet.eu file: 3,833,437 bytes, 8,774 records; sha256 `fa60938ce00c0cc3dc684755c8cd8251f2e3324271e7e565531d06f4c02c09a1`; old/new results exactly match (109 Psc b/c, excluding retrieval time).
- Replay helpers `LiveLarge.kt` and `LiveTpf.kt` take the intact product above; compile with the files/classpath in `repair_audit/fits_lightcurve/run-host-replay.sh` (add these sources). No generated observations are checked in.

## Scientific checks and boundaries
- A catalogue harmonic is not decisive without actual timings in the co-occurring local and catalogue windows in at least two long cycles. Geometrical timestamp coverage does not demonstrate two flux detections. No new FAP or detection threshold.
- [Paczyński point-source/single-lens model](https://ntrs.nasa.gov/citations/19860051363): stable evaluation at high impact separations and shared light-curve implementation. It is not a binary lens, mass determination or an orbital fit.
- Compare only physically compatible spectra with verified provenance and target correspondence, common observable/unit, positive uncertainties, usable overlap and compatible measured resolution. Unknown/unverified data do not enter a quantitative verdict.
- [IVOA VOEvent 2.0](https://www.ivoa.net/documents/VOEvent/20110711/REC-VOEvent-2.0.pdf): unknown observation UTC does not acquire a made-up ISO time; BJD/TDB remains a separately labeled numerical value.
- References: [NASA FITS BINTABLE records](https://fits.gsfc.nasa.gov/users_guide/users_guide/node48.html), [STScI TESS sector bulk index](https://archive.stsci.edu/tess/bulk_downloads/bulk_downloads_ffi-tp-lc-dv.html), [ASCOM Alpaca abort contract](https://www.ascom-standards.org/library/html/M_ASCOM_Alpaca_Clients_AlpacaTelescope_AbortSlew.htm).
- No physical telescope commands were sent. No signature, release publication, Android emulation or physical-device outcome is implied by host evidence.

## Physical mount
Failing, stale, unmatched, detached, or unconfirmed status is not a mechanical
result. Additive transport checks require matching Alpaca transaction receipts
and independent state readbacks, and distinguish NexStar GoTo cancellation from
motion/tracking confirmation. Coordinate validation rejects invalid requests;
USB detach notices no longer claim motors have stopped. Exact driver mechanics,
axis limits and safe operating envelope still require the appropriate mount and
physical safeguards. No test issued a command to a physical device.

Independent science checks: 2/2 focused harmonic timing tests, 5/5 focused
Paczyński, spectral compatibility and timestamp tests. The official VOEvent 2.0
XSD accepts both an unknown-observation-time packet and one with explicit verified
UTC. The latter does not supply a fabricated position error radius. Real
[OGLE-2015-BLG-0001](https://ogle.astrouw.edu.pl/ogle4/ews/2015/blg-0001.html)
is ground-based, not Roman. The exact observational product (SHA-256
`f9c6e1ca91e0f16b2e00240d01410916f93f8b13e549dad4a111a6c3b5ee9186`)
replayed 5,025 points with PSPL t_E = 70.69540314 d and χ² = 21967.37429,
against flat χ² = 551532.14446; no separate planet inference. Both official
alternate hosts delivered the same SHA-pinned photometry.
After a deliberate process kill in coarse fitting, a fresh JVM reproduced the
uninterrupted filtered OGLE profile JSON and residual CSV exactly. The new
residual CSV SHA-256 was
`6ea57610921b9cf950b3461ddff4febf029a8c72ffcf668cfb503a64308381ce`.
A pre-event control was separately replayed; it is not an empirically calibrated
false-alarm rate. Two offline downloader tests cover official mirror fallback and
rejection of a wrong content hash.

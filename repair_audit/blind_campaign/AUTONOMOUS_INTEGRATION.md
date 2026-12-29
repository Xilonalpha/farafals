# Autonomous discovery integration: what this lot does and does not establish

## How to reach the new paths

In XILON Discovery → Autonomous Planet Hunter, select the starting SPOC sectors
and a campaign before pressing Start. The manual session preserves its selected
sectors and campaign across WorkManager recovery. Each campaign uses its own
digest-bound cursor/checkpoint; the existing all-indexed route retains its original
cursor. STOP invalidates the session token before further persistence or alerts.
Existing periodic/foreground scheduling is reused; Android controls scheduling.

- **No recorded event:** select the real MAST sector-index intersection; check
  NASA TOI, NASA confirmed hosts, Exo.MAST TCE and ExoFOP CTOI membership. Known
  entries exclude a target only from this particular campaign. An unavailable
  CTOI result is neither a zero count nor an exclusion; the worker pauses/retries
  without marking that target searched. No other archive is implied by the label.
- **Known hosts:** select confirmed-host membership, not a catalogued period.
  Search A blindly and test the fixed local ephemeris in chronological B. Residual
  masks come from accepted A fits; a stand-alone harmonic review stops rather
  than applying a catalog ephemeris. Holdout failure is not independent recovery.
- **Single-dip review:** screen the selected index **union** rather than requiring
  two sectors. Process one original product at a time; a qualifying screen record
  has BTJD, product URI, sector and SHA-256, with no assigned period, FAP or
  confirmed event. More than one or no qualifying isolated dip is unresolved.
  JSON and CSV keep a separate mono screen record, not a periodic candidate.
- **All indexed:** keep the existing Hunter pipeline and its validated time-grouped
  preprocessing. New paths use native timestamps after the existing QUALITY/flux/
  preprocessing checks. Fit/duration/depth/epoch/grid and trimming thresholds are
  not relaxed to produce positive results. The fixed detrending window, resource
  checks, depth/EB policy and currently selected sector plans still limit scope.

The Advanced Discovery MAST Batch preset **Hunter SPOC** imports the next batch
of unique real TICs from Hunter's checksum-verified local seed indexes. It needs
a fresh index from Hunter and accepts no TOI or orbital period as roster input.
Its page size only controls how many jobs are queued per tap; a subsequent tap
continues on the same roster. A changed fingerprint restarts the selector. The
Batch queue remains a foreground project screen and its paging cursor is not a
durable Worker campaign. Each job opens one selected 120-s sector (if supplied by
the roster), runs BLS on original timestamps and runs residual BLS. Confirmed
planet presets remain available as controls. The results count review work, not
planet discoveries. Sparse residual peaks lacking independent checks remain
unvetted; a known host does not identify a residual signal.

## Scope of vetting and originality

The standalone Real Vetting path accepts verified chronological FITS evidence
without matching a TCE or borrowing an archived false-positive disposition.
The interactive RAW FITS result calls it automatically. It reports measured or
unavailable diagnostics and scoped source provenance in the vetting data/export.
Astrophysical warnings, RUWE and a circular Gaia contamination estimate do not
prove a false positive. A same-TIC TOI/CTOI row without a verified common
timescale/ephemeris is unresolved, not a signal match; matching harmonics are
explicitly review-only. A TCE is not necessarily a planetary interpretation.
The background Hunter's automatic checks are A/B repeatability and the existing
odd/even, off-phase, EB and catalogue checks, not a full pixel/astrometry dossier.
ExoFOP describes the community candidate download schema in its
[official functions guide](https://exofop.ipac.caltech.edu/tess/Introduction_to_ExoFOP_php_functions.php).

This lot does not establish all eligible products/sectors/cadences, every
catalogue at signal level, physical aperture contamination or astrometric epoch
propagation, a population-validated photodynamical/centroid classifier,
independent residual vetting for every peak, calibrated false alarms, or
device behavior across Android 11–16. It does not change DIP/SPARK, TESS Survey
Scout's TOI-only mode, or official SPOC FAP import. No period or
measurement uncertainty is fabricated. See [the real-data pilot](README.md)
for the actual cohort, negative controls and zero promoted candidates.

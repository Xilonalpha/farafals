# Kepler DR25 reference controls (research only)

Source: [NASA Exoplanet Archive: simulated data for completeness and reliability](https://exoplanetarchive.ipac.caltech.edu/docs/KeplerSimulated.html).
This protocol is a check of **published Kepler DR25 products**, not of the TESS
Hunter or an independent measurement of the Kepler pipeline. The simulations
are never presented as observed planets. See [NASA TESS documentation](https://heasarc.gsfc.nasa.gov/docs/tess/documentation.html)
for the distinct TESS instrument, cadence, release and data products.

Fixed before computing the results:

- Read all seven provided DR25 simulated Robovetter TCE tables, and all three
  provided pixel-level injection efficiency tables. Check byte hashes, file
  group, actual line count against the declared count, field schema and preserved
  run/event identifier. Count distribution by group, never pooled across
  transformed versions of the same Kepler sources.
- For injections, report exact `Recovered` tallies, descriptive fractions of
  injected **signals**, and distinct KIC targets. Check the TCE identifier in the
  matching group's Robovetter result, retaining unjoined recoveries as missing;
  if a TCE is reused by different injections, report it explicitly. Separately
  report depth strata <100, 100–<1000, 1000–<10000 and ≥10000 ppm, plus missing
  and invalid. Depth bins describe data and never filter the total.
- For inverted/scrambled outputs, use PC/FP counts **conditional on the TCE
  having been emitted**. Do not divide by detected TCEs and call it a star-level
  false-alarm probability. The power of a particular signal search and the
  reliability of a candidate sample are different quantities.
- The Robovetter's printed labels are reference data, not outputs of this
  replay, TLS, or SINTESYS. Neither the duty cycle, synthetic transformations,
  trial grid, source selection, contemporaneous controls nor algorithm is
  exchangeable with TESS. No thresholds, FAP or alerts may be transferred.

Reproduce with Python 3 standard library:

```bash
python3 repair_audit/reference_methods/replay-dr25.py /path/to/official-tables
```

Local filenames, official URLs, SHA-256, byte sizes and declared counts are
in `dr25-products.tsv`. The replay performs streaming fixed-column reads and
uses a temporary disk SQLite database for distinct KICs and exact TCE joins.
The supplied counts are deterministic inventory/diagnostic quantities, not
confidence intervals or estimates for any other survey.

### Schema discrepancy uncovered by the strict parser

Before calculating results, the validator rejected a raw `Recovered=2` entry:
the IPAC description and [NASA KSCI-19110-001, §4.1](https://ntrs.nasa.gov/api/citations/20170009553/downloads/20170009553.pdf#page=12)
enumerate only 0 and 1. Preserve 2 as an unrecognized status, included in all
denominators and bucket counts, but **not** counted as positive flag 1. As an
exploratory diagnostic, independently compare the supplied recovered/injected
period ratio to 1, 1/2, 2, 1/3, and 3, at a relative tolerance of 0.1%.
This defines a descriptive ratio bin, not a reconstruction of NASA classification.
Report ambiguous label counts and missing joins separately; incoming codes
other than 0, 1, and the explicitly quarantined 2 remain errors.

Three independently repeated HTTP 200 downloads were byte-identical but
disagreed with their own IPAC row header: INV 19,531 vs 19,536; SCR1 24,209
vs 24,213; SCR2 24,217 vs 24,222. The replay now pins declared and physically
parsed counts separately in the input manifest. Such tables are labeled
`MISSING_ROWS_VS_HEADER` and only support exact inventory of the available
bytes; they do not pass a population-completeness gate. Any new mismatch or
new source bytes triggers re-verification. The cause of the existing header
differences was not established.

### Verified results for these exact upstream bytes

| Group | Injection rows (distinct targets) | Label 1 | Label 2 (unresolved) | TCE data rows / header |
|---|---:|---:|---:|---:|
| INJ1 | 146,294 (146,294) | 44,791 | 586 | 45,377 / 45,377 |
| INJ2 | 33,978 (33,978) | 18,585 | 312 | 18,897 / 18,897 |
| INJ3 | 19,712 (9,856) | 8,008 | 4,590 | 10,502 / 10,502 |
| INV | — | — | — | 19,531 / 19,536 |
| SCR1 | — | — | — | 24,209 / 24,213 |
| SCR2 | — | — | — | 24,217 / 24,222 |
| SCR3 | — | — | — | 19,811 / 19,811 |

Of the 5,488 rows carrying label 2, 5,414 have returned periods near 1:2,
2:1, 1:3 or 3:1 under this exploratory tolerance (567 INJ1, 294 INJ2,
4,553 INJ3). Four fall in the 1:1 bin and 70 in OTHER. Thus the alias
pattern is strong, but the code is not an authoritative synonym for one
alias rule. For comparison, the [DR24 report](https://exoplanetarchive.ipac.caltech.edu/docs/KSCI-19094-002.pdf#page=9)
explicitly documents an alias category; that is not sufficient to redefine
the undocumented DR25 flags. Neither flag is reinterpreted for SINTESYS.

Full receipts, exact TCE associations and depth strata are in
`dr25-products.tsv` and `dr25-summary.json`. Two independent program
replays produced byte-identical JSON, and a separate plain line-count
check reproduced all three TCE header discrepancies on fresh downloads.

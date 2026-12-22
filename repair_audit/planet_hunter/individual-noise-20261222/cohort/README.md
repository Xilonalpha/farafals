Frozen independent selection from official NASA TAP and TESS EBs sector 1–26
metadata. `collect.py` obtains those 29 public source files into an existing
`inputs/` directory; `metadata-sha256.txt` records retrieved-byte identity.
`freeze-roster.py /path/to/repository` selects three per eligible stratum
by SHA rank, excludes the preceding 19+7 and 18 cohorts, and selects the
earliest adjacent two-sector pair. The weak stratum had zero eligible unused
objects, reported without substitution. `fetch.py` fetches the actual named
FITS and records SHA-256. Scripts are frozen provenance; live index revisions
can change selection so use manifest.tsv and the parent reproduction script
for an exact repeat.

For the third-sector sample, before evaluating any results take the earliest
available sector C > B for each newly selected TIC in the same sector index
snapshot. Six objects qualify. The real product identity and exact hashes are
in multi-manifest.tsv; conditional analysis selects only preexisting qualifying
frozen A hypotheses, never ephemerides optimized in B or C.

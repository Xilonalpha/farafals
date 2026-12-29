# TESS product coverage: seven scoped TICs, 21 December 2026

The [STScI bulk manifest](https://archive.stsci.edu/tess/bulk_downloads/bulk_downloads_ffi-tp-lc-dv.html)
still lists 110 standard and 84 fast light-curve scripts (including separate
campaign 1751). The actual [MAST CAOM service](https://mast.stsci.edu/api/v0/_services.html)
was queried independently for seven known targets, without orbital periods,
search scoring or FITS downloads. A 5-row page size forced the multi-page
route and a separate 500-row query provided the comparison:

| TIC | MAST rows | 5-row pages | 20/120s LC files |
|---|---:|---:|---:|
| 34068865 | 16 | 4 | 13 |
| 204376737 | 7 | 2 | 5 |
| 231717326 | 8 | 2 | 6 |
| 259377017 | 13 | 3 | 11 |
| 261135533 | 5 | 1 | 3 |
| 307210830 | 55 | 11 | 47 |
| 410153553 | 24 | 5 | 21 |
| **Total** | **128** | **28** | **106** |

Complete scoped records matched between query widths. All 106 exact
light-curve names matched the bundled standard/fast index for these TICs;
22 other CAOM records (such as data-validation products) were not counted as
light curves. Neither result proves all already eligible TESS combinations
were downloaded, empirically usable, or scientifically validated. A sector
with both cadences is not independent twice. The short and fast products
remain separate; no revisions are chosen silently and no detection policy
changes. MAST responses do not constitute a versioned server transaction.

```bash
PYTHONDONTWRITEBYTECODE=1 python3 repair_audit/planet_hunter/test-tess-target-coverage.py
python3 repair_audit/planet_hunter/audit-tess-target-coverage.py \
  --cache /tmp/caom-new --page-size 5 \
  34068865 204376737 231717326 259377017 261135533 307210830 410153553
```

The pinned gzip preserves all actual pages (including response bytes for
the 5-row queries). The test exercises metadata agreement, duplicates,
truncation, both cadences and unresolved variant handling. It does not
rerun network access in CI.

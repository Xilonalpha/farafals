# Scoped catalogue continuations

The existing 60 arcsec cone still provides positional evidence only. A matching
catalogue row is not confirmation of identity and empty pages are not exclusions.
SIMBAD TAP orders by its numeric oid; ESO TAP by obs_publisher_did. VizieR ASU
orders Gaia DR3 by the exact 64-bit Source; VSX and ASAS-SN use the CDS-assigned
record number strictly as a retrieval cursor within one table and mirror. Those
numbers never replace the astronomical object identifiers displayed/exported.
The source table, returned column schema and published dataset metadata remain
fixed while visiting VizieR pages. Rows are not mixed across provider mirrors.

Each page requests up to 51 rows. An empty validated continuation signals the
observed end of this exact ordered request; a short page does not. Field syntax,
strictly increasing cursor sequence, complete HTTP transport and table/schema
are checked. On an outage, bad order, unsupported continuation or the mobile
20-page operational budget, any previously verified rows remain available with
an explicit incomplete status, last accepted cursor and page count. A first-page
pagination incompatibility can only fall back to the existing labeled preview.
Exoplanet.eu remains the distinct complete-transport bulk request with local cone
screening, not a cursor query.

Live production Kotlin query-builder/parser/pager with official CDS Harvard
ASU transport completed each scope (each two verified responses, including an
empty continuation): Gaia DR3 near TOI-700 25 positional rows, VSX TOI-700 1
positional row, and ASAS-SN J102525.66+284707.1 1 positional row near the authors'
published coordinate. Unit controls cover 113 rows across the old cap, short
pages requiring continuation, malformed and misordered pages, and later
outage. Direct SIMBAD and ESO ordered TAP login-free probes timed out; their
new live cursor paths are not claimed verified by those probes.

## PHT II source correction

On 2026-12-21, official CDS Harvard ASU returned a valid envelope containing
an explicit "Table or Catalog not found" for J/MNRAS/501/4669, table1 and table2
(and a successful envelope for Gaia from the same mirror). The nominal CDS TAP
endpoint failed with 503/timeout. An arbitrary page key on these responses
would not constitute a scientifically valid integration.

Eisner et al., DOI 10.1093/mnras/staa3739, section Data Availability, states
that the article's planet candidates were uploaded as CTOIs to ExoFOP-TESS,
with citizen-science classifications archived separately in PHAD. The
existing ExoFOP-TESS CTOI CSV and NASA TOI keyset routes are retained, and
the nonexistent/undemonstrated VizieR PHT fallback is no longer queried or
presented as catalog evidence. ExoFOP records are not automatically asserted
to belong to the paper or to be planets. Historical entries in Room are not
deleted. TIC stellar metadata and the independent VizieR positional audits
remain separate from the removed PHT fallback.

Paper: https://arxiv.org/abs/2011.13944
ASU identity probe: https://vizier.cfa.harvard.edu/viz-bin/asu-tsv?-source=J%2FMNRAS%2F501%2F4669%2Ftable1&-out.max=2

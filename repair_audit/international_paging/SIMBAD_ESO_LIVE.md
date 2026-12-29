# SIMBAD and ESO provider check, 2026-12-21

Run the read-only, exact-provider controls:

    python3 repair_audit/international_paging/probe_simbad_eso.py /tmp/sintesys-tap-evidence

The script records exact endpoints and ADQL, HTTP code and diagnostics,
observed byte count, raw body and SHA-256. These probes are not cached fixtures.
The Android application route and its ordered continuation are separately
gated by the production Kotlin InternationalLiveTest. A provider returning
a fallback preview no longer passes the SIMBAD/ESO continuation assertion.

## What reached the provider

- ESO VOSI availability returned HTTP 200 and announced available. SHA-256
  d35fa4dec428303cf303d33e5d7610802a408fa66496b5833cd210bc585d5c1f.
- ESO VOSI tables returned HTTP 200, 1,478,390 bytes. SHA-256
  59fceb39c2ccead685f0e68e927e1540355827cbbbd222e64968da5fe90f23a7.
  Its ivoa.ObsCore metadata documents obs_publisher_did as unique per publisher
  and obs_id as shared by several calibration datasets of one observation.
  It also describes s_ra/s_dec as FK5/J2000, so the existing cone evidence is
  numeric-centre screening, not an exact cross-frame match.
- ESO synchronous TAP_SCHEMA/known-field GET returned HTTP 502
  (5a08d6cd534f969e545144b8c360d87d4eff01bd8facf14024f007db4db3dfc8);
  a minimal ObsCore POST also returned 502. Exact cone and target GETs
  timed out at 80 seconds, with zero data bytes. Successful VOSI metadata
  is not evidence that these scientific queries or their continuation ran.
- Strasbourg SIMBAD hosts returned HTTP 404. South African IDIA returned
  HTTP 503. Harvard official mirror returned HTTP 504 for the narrow
  TOI-700 lookup (86e00756cd5dc8ed2447a9e6707124a8e8aa4dece70ac651a9aaedb3403dbfa4)
  and its VOSI requests timed out. The official CDS notice states that the
  Harvard mirror contains ingestion through 2026-10-14; that historical
  cutoff remains annotated even when that mirror next responds.

No new SIMBAD/ESO catalogue rows or validated empty continuations were
observed. These are endpoint observations from this test environment only,
not a statement that all services are globally down or that there are no
astronomical records. Tests against controlled rows exercise cursor escaping,
repeatable observation identifiers, publisher-ID evidence and refusing TAP
overflow as a true end. Provider diagnostics carry only host/outcome, not
response body or credentials.

Official metadata:
- https://archive.eso.org/tap_obs/availability
- https://archive.eso.org/tap_obs/tables
- https://www.eso.org/cms/eso-data/programmatic-access.html
- https://simbad.cds.unistra.fr/

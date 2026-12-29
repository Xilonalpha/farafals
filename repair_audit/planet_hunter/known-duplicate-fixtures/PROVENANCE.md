# Known duplicate Android replay fixture

Archived official responses retrieved 2026-12-22 UTC; exact bytes pinned in `../known-duplicate-SHA256SUMS`.

- Exo.MAST `https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/376981340/tces/` (`376981340-tces.json`); the three event-specific `info/?tce=1&sector=...` responses use `s0042-s0042`, `s0042-s0043`, `s0043-s0043`.
- Exo.MAST `https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/610976842/tces/` (`tce.json`) returned `{"TCE":[]}`.
- NASA Exoplanet Archive TAP (`https://exoplanetarchive.ipac.caltech.edu/TAP/sync` with `format=json` and ADQL `select tid,toi,tfopwg_disp,pl_orbper,pl_tranmid,pl_trandurh from toi where tid in (376981340,610976842)`): `toi.json`.
- Same TAP (`select pl_name,tic_id,pl_orbper,pl_tranmid from pscomppars where pl_name='K2-295 b'`): `planet.json`. Generic BJD not treated as guaranteed TDB.
- MAST Portal POST `https://mast.stsci.edu/api/v0/invoke` with form field `request` containing `{"service":"Mast.Caom.Filtered","format":"json","pagesize":500,"page":1,"params":{"columns":"*","filters":[{"paramName":"obs_collection","values":["TESS"]},{"paramName":"target_name","values":["610976842"]}]}}`: `610976842-mast.json`; COMPLETE, zero returned rows under this exact predicate. This is not a proof of absent TESS image coverage.
- Real FITS are not committed; the fetch script downloads exact products using the official MAST file API and validates SHA-256. Original 42/43 light curves and target-pixel files are products of TIC376981340; the counterpart has no products in the completed target-name lookup. Do not assign those FITS to TIC610976842.
- RAVEN Table 11 (https://doi.org/10.1093/rasti/rzag080) identifies TOI-4528.01 as a duplicate of TOI-4545.01, K2-295 b. A duplicate known-planet detection with a FA catalog disposition is neither a physical null nor a planet-like astrophysical contaminant challenge. Do not count this as an FAP/FPP denominator.

This test is a scoped Android known-event replay of production numerical and catalog functions; not a Worker START receipt. S42/S43 are not configured routine HunterSectorPair entries. `NO_RECORDED_EVENTS` excludes both official events; the independent search runs before reading ephemerides. A TPF control warning is preserved, not reinterpreted as rejection. Both TICs remain distinct identities. Generic instrumentation skips this fixture-dependent test; the API35 Hunter device workflow executes it explicitly after existing autonomous acceptance, and the script fails unless its dedicated test and receipt pass.

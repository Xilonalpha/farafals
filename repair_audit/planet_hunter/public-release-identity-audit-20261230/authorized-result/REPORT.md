# Scoped public Gaia astrometry recovery and reciprocal release bridge

The previously recovered 23-source astrometry response was restored **byte-identical**, including its original VOTable status OK followed by OVERFLOW. The source set is exact (23 unique expected DR3 aliases, Python and independent SQLite). This restores custody, not provider completeness or astronomical identity qualification.

Under the approved fixed two-stage bridge protocol the full incident DR2/DR3 union count returned HTTP 200 and a single value of 23. Its VOTable explicitly ends in QUERY_STATUS=OVERFLOW. Thus we cannot certify that this is a complete count; the required completeness gate failed, and no row enumeration was performed. No reciprocal bridge pairs can be certified from a count alone, even if its value equals the number of sources. The previously frozen roster and all quarantines remain unchanged.

Two requests only, no retries, no alternate providers, no sky-neighbourhood, no protected identifiers, no photometry. Individual query and response payloads are privately retained; only aggregate evidence is committed. No change to production or statistical thresholds. FAP/FPP/NFPP, physical independence and contamination qualification remain open.

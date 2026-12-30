# Verified paired public CDPP across early TESS observations and Sector 109

No photometry or protected membership was accessed. The initial prespecified reuse of all three already retained earlier full public native CDPP tables (S1–3) gave zero common native hosts with the complete S109 metadata set; this negative result is preserved, not repeated.

A second prespecified, outcome-blind public metadata design then ranked early sectors 1–54 solely by the number of common native product identities in the complete S109 public frame. Previously attempted S1–7 were excluded, and the four highest remaining public count sectors were frozen before any CDPP retrieval: S32 (1,306), S33 (1,130), S34 (1,123), S31 (894). The frozen record contains only aggregate sector counts and public full-table URLs. No TCE outcomes, precision or protected identities influenced sector selection. Four distinct official MAST CDPP files each returned HTTP 200 on one request. Original raw bytes and hashes are conserved locally.

All **4,453** new early-late TIC-sector pair records have exact planned-detector and native LC matches and official CDPP in both sections. These represent **3,814 distinct hosts**, not independent observations. 4,125 pairs on 3,544 hosts have no TCE in the S109-only historical catalog; this does not certify absence of planets or real signals. All 4,453 paired records have finite positive 1h CDPP in both sections.

Use the same previously declared contextual optimistic 2-day period, 1-hour transit, up to 14 centers per generic 27.4-day hull, independent-event approximation and SPOC's contextual 7.1 reference (not a Hunter gate). Both sectors must satisfy depth^2 * 14 >= (7.1 * CDPP)^2. In the 3,544-host stratum without a listed S109 TCE:

| Injected depth context (ppm) | Optimistically compatible paired records | Distinct hosts | Max detector-disjoint geometric pairs |
|--:|--:|--:|--:|
| 50 | 19 | 18 | 9 |
| 80 | 119 | 102 | 16 |
| 120 | 423 | 361 | 16 |
| 300 | 2,227 | 1,903 | 16 |
| 800 | 3,076 | 2,635 | 16 |

All 20 predeclared depth-duration combinations and both strata are reported. Exact rational and separate decimal inequality results agree; every graph maximum agrees with independent SciPy and the equal-size vertex cover, and each maximum is attained by distinct TICs. At most 16 detector-disjoint pairs are possible in these four early sectors against the single late S109 sector. The actual early/late observation windows, temporal noise dependence, blend/source identity, TCE adjudication and protected disjointness remain unverified. Geometry and optimistic precision are not actual sensitivity, independent controls, or a statistical population; **zero newly certified independent nulls**. No selection/release of candidates, actual FITS downloads, or protected data. The original protocol remains frozen; FAP/FPP/NFPP unavailable.

Reproduce from the previous pinned public native index shards and planned tables, original public S1–3 and S109 evidence, and the four official CDPP CSV paths in NEXT_ACQUISITION.json. Run audit.py for the preserved negative test; prepare_next.py reproduces the predefined sector-count priority; audit_next.py calculates paired precision on the downloaded files. Both calculations returned byte-identical JSON on independent reruns. This research branch retains aggregate evidence and code only.

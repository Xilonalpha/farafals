# Public multi-sector paired precision and exact three-partite geometric capacity

Previously the complete S109-only metadata comparison had 4,453 early-late pairs, 3,814 distinct hosts, and a maximum detector-disjoint arrangement of 16. The present predeclared extension retains the same four early native sectors S31–34 and adds late S105–108 to S109, without using prior S109 TCE labels or selecting a target sample.

Eight distinct whole-public official [MAST native TP index](https://archive.stsci.edu/tess/bulk_downloads/bulk_downloads_ffi-tp-lc-dv.html) and [CDPP](https://archive.stsci.edu/tess/bulk_downloads/bulk_downloads_tce.html) requests succeeded HTTP 200 on the first attempt. S105/106 whole CDPP and four TP indexes are new. S107/108 original whole CDPP tables were not retained in the earlier reference archive (only selected reference rows remained), so we recovered the **exact prior pinned SHA-256** of both whole public tables. No private/reference roster or photometry read; no target-specific query, no execution of provider download scripts, no FITS. Exact raw bytes and receipts retained locally. LC indices previously received are reused without new requests.

- Across S105,106,107,108,109, all 60,850 native LC rows have same-revision TP, unique planned detector, and exact CDPP metadata. There are 36,579 distinct late TIC hosts, with repeated visits not counted as independent.
- For early S31–34 against these five late sectors, **14,869** exact paired metadata records on **6,406** distinct hosts. All pairs have finite positive 1h CDPP. The geometry contains 207 detector-pair edges and the exact maximum is 30 detector-disjoint pairs, all attainable with distinct TICs. This is +14 over S109 alone, not 30 independent certified controls.
- Same previously fixed optimistic physical context (2 d period, 1 h duration, 14 nominal centers per 27.4-day hull, independent-event approximation, SPOC contextual 7.1, not Hunter gate). Both sectors satisfy depth^2*14 >= (7.1*CDPP)^2. No TCE label selection, actual observation masks, significance or calibrated sensitivity.

| nominal depth ppm | S109-only pairs | all five late-sector pairs | distinct public hosts | exact detector- and TIC-disjoint max |
|---:|---:|---:|---:|---:|
| 50 | 20 | 52 | 25 | 16 |
| 80 | 122 | 302 | 148 | 28 |
| 120 | 434 | 1,221 | 547 | 29 |
| 300 | 2,291 | 6,585 | 2,933 | 30 |
| 800 | 3,243 | 10,064 | 4,502 | 30 |

All 20 duration/depth configurations and 297,380 exact rational/decimal condition checks are conserved. Every detector maximum independently verified by SciPy matching and exact equal-size vertex cover. A key correction: three configurations at 50 ppm have a strict gap between the detector-only maximum and the joint distinct-star maximum. The geometry-only maxima 13,17,20 at 0.5h,1h,2h could not be attained with distinct TICs. Exact three-partite branching proves maxima **12,16,19**, respectively, in 196,346,4,094 memoized states. The proof branches on a selected active vertex: every feasible solution either excludes all its incident triples or includes exactly one; after inclusion delete all triples sharing any of its three vertices. The minimum cardinality of distinct active vertices in the three partitions is a valid integer upper bound for pruning. The independent MILP proposals gave integer witnesses of the same sizes, verified by exact disjointness; the solver's optimality claim was not necessary for the exact upper proof. No public target roster is emitted. All other configurations already attained the exact detector upper bound.

Both independent repeated audit and exact-gap outputs are byte-identical. These are geometric/precision design numbers, not actual photon evidence or independent null certification. The 25 potential weak-depth hosts may have real signals, shared noise, unsuitable coverage, or identity conflicts. No new candidate selected or released. Certified independent nulls remain zero and FAP/FPP/NFPP are not calibrated. No production changes, protected data, or APK.

Reproduction: pinned public native index shards and planned tables, original public S31–34 and S109 resources and S105–108 LC indices from previous work, and this report's ACQUISITION.json source URLs/hashes. Execute audit.py and exact_capacity.py twice; all output JSONs match the preserved aggregate. 

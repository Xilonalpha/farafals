# Public artificial-injection source-level audit (descriptive)
The predeclared aggregation verifies the six original NASA DR25 synthetic PLTI and Robovetter table hashes, uses only anonymous exact equality of public KIC and TCE keys, and checks the TCE host against both tables. Protected populations, photometry, and provider credentials were not accessed. The repeated result is byte-identical.

| Artificial population | Event rows | Distinct KIC keys | Any documented flag1 | Any associated TCE (flags 1/2) | Any associated PC | Any PC linked to flag1 |
|---|---:|---:|---:|---:|---:|---:|
| On-target planet (INJ1) |146294|146294|44791|45377|38668|38381|
| Off-target transit (INJ2) |33978|33978|18585|18897|8805|8703|
| Eclipsing binary (INJ3) |19712|9856|5711|7938|3931|2273|

INJ3 has exactly two injected event rows per source. Counting 19,712 independent hosts would double the actual denominator. Among 9,856 source keys, 3,931 (39.884%) have at least one associated synthetic TCE labelled PC; seven have both PC and FP associated TCEs. Of those 9,856, 2,273 have a PC associated with a documented flag1 event, while flag2 semantics remain unverified. On-target and off-target PC-bearing source fractions are 26.432% and 25.914%, respectively. These are descriptive outcomes of the supplied artificial populations, not the rates expected in the sky. All three groups have mutually disjoint exact KIC keys (190,128 distinct total); exact KIC inequality does not establish astronomical or statistical independence.

This separates event multiplicity, TCE multiplicity, source multiplicity and vetting disposition. The comparison illustrates why a synthetic PC label is not ground truth and why source-level denominators matter. It supplies **no** qualified Hunter terminal nulls, no FAP/FPP/NFPP estimate, no evidence of equal-FAR superiority and no transferable Kepler-to-TESS calibration. It does not change any threshold or frozen protocol. Stop this metadata audit here.

Official input: https://exoplanetarchive.ipac.caltech.edu/docs/KeplerSimulated.html (DR25 synthetic PLTI and Robovetter tables; KSCI-19110 and KSCI-19114).

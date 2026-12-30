# Direct observation-weight verification and measured grid contrast

The two exact previously authorized public fixture archives (18071918422 / 18074932990) were restored byte-for-byte, with no new provider query. Both original discovery A FITS payloads match the SHA-256 receipts. The independent reproduction of the actual code's strict QUALITY, grouping, grouped-median trend, clipping, and actual A-only stored mask preserved all prepared-input words. The grouped INDEX_ROSTER A goes from 29,426 admitted raw rows to 3,272 grouped rows, then 3,084 residual rows after the one recorded mask. The native KNOWN_HOST_RESIDUALS A retains all 30,304 admitted rows without a mask.

For each terminal selected branch, the independently constructed Astropy Prepared SHA-256 matches all 12 original native rank sidecars exactly. The additional first-pass grouped input also matches its 12 native rank roster. This verifies the actual prepared A arrays, including original normalized uncertainties, rather than inferring the total weight solely from fit parameters.

Direct weights W (ordered binary64 sum) are 9,392,654,988.20109 for grouped pass 2 and 17,105,925,243.734112 for native pass 1. Independent fsum comparison agrees within 3.02e-15 relative; reconstructed weight from every sealed native fit agrees within 3.42e-14 relative. Grouped pass 1 W is 9,971,073,109.679615.

## Apply the exact mathematical bridge to actual measured grid scores

All six raw grid archives match their custody manifest hashes, exact 108-byte commit format and discovery input identities. Every one of the 29,162 observed ordinal words is positive and finite. For these existing measured words, Q=W*SR² is the diagonal weighted two-level fit improvement, using the exact reconstructed weight of its A pass. The conversion preserves ordering within each grid.

| Fixture and pass | Grid | Ordinals | Maximum sqrt(Q) |
|---|---|---:|---:|
| Grouped pass 1 | Standard | 4,096 | 175.640781 |
| Grouped pass 2 | Standard | 4,096 | 19.873517 |
| Native pass 1 | Short review | 2,823 | 15.396163 |
| Native pass 1 | Ultra review | 5,860 | 8.366272 |
| Native pass 1 | Standard | 4,096 | 42.710090 |
| Native pass 1 | Dense phase review | 8,191 | 44.809032 |

The grouped pass-2 standard maximum matches the Astropy selected conditional z maximum within 1.4e-12 absolute. The native standard/dense maxima differ, and the shortlisted native maximum of 44.759504 is between them. The 8191-grid extra search and the adaptive residual passes are not independent trials or matched false-alarm-rate experiments.

The source of the existing coherent lane (HunterCoherentShadow.kt, blob 36536a38f2c38835cd46bdfcb1049d3a3349e6e6) computes the projected weighted normal equations with a separate intercept for each of the two A segments; the recorded positive gain is rhs²/info. Thus it is also a diagonal weighted SSE improvement **within its own nuisance model**, not an identical model or joint null statistic. Its already independently reproduced actual maximum Q=2100.153764053126 (12,800 finite templates), explicitly not certified comparable to BLS/native likelihood in its worker receipt. No new coherent replay was needed, and no existing comparability flag is changed.

This is useful evidence of a shared dimensional mathematical scale for the **observed A photometric contrasts**, not proof of homogeneous null distributions. No raw B optimizations, new threshold, mask changes, detector promotion, whole-family maximum, or FAP/FPP/NFPP were made. Retain the research-only formula, continue full-family and conditional noise model verification; all original protected populations remain sealed.

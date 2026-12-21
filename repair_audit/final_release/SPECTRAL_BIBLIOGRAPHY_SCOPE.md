# Spectral data provenance audit — integration-rc123, base fcd6946

This covers five Kotlin sources, not every spectroscopy UI path or service.

| Kotlin file | Semantics checked | Verdict |
|---|---|---|
| `data/repository/exoplanet/PublicSpectralDatasetRegistry.kt` | Stable IDs, explicit alias lookups, DOI metadata, provenance and numerical gate | **Fixed**: Rustamkulov's PRISM paper has DOI 10.1038/s41586-022-05677-y, not Alderson's G395H DOI. Four bibliography entries are retained without untraced spectral bins. |
| `data/repository/exoplanet/PublishedWasp39Transmission.kt` | Pinned bytes, observation identity, instrument, IPAC header/units, finite and strictly ordered bins, asymmetric uncertainties, CSV metadata | Alderson G395H DOI/bibcode are consistent. The percent-to-ppm factor of 10,000 is correct. Parser is specific to the pinned product, not a general IPAC/observatory extractor. |
| `data/repository/exoplanet/AtmosphereDecoderCatalog.kt` | SHA-256, column schema, finite values, wavelength edges, order-specific monotonicity and the observed-versus-model fields | Observations and reference/no-molecule model columns remain distinct. Residual ppm is a difference, not detection significance. |
| `service/PlanetarySpectralAnomalyService.kt` | Lookup and benchmark provenance gate, short circuits, TAP query scope, residual matching, uncertainty and significance assumptions | Deleted uncalled hard-coded numerical copies with bibliographic citations but no verified row provenance. Quantitative comparison still cannot run with a bibliography-only reference. The TAP check is for confirmed planets and does not establish a spectroscopy disposition. The dormant 0.08 µm nearest-bin rule, covariance assumptions and heuristic residual labels are not validated for a new quantitative reference; do not activate that path based on this audit. |
| `domain/model/exoplanet/PlanetarySpectralAnomalyModels.kt` | Observable/unit and origin enums, default false primary verification, null vs unavailable comparison metrics | Existing model gate kept; bibliography references are not observations. Scope does not establish accuracy of every dormant anomaly class or scientific probability. |

Primary references: [Rustamkulov et al. PRISM](https://www.nature.com/articles/s41586-022-05677-y), [Alderson et al. G395H](https://www.nature.com/articles/s41586-022-05591-3), [Feinstein et al. NIRISS](https://www.nature.com/articles/s41586-022-05674-1). The latter two pinned real assets remain unchanged. No FAP, new molecular detection or Android exercise claimed.

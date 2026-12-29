# Conserve unresolved autonomous single-dip campaign receipts

Exact applied predecessor: 285961744dc261dd94a4a2e1d96c96d1c479a9c0.

Source defect: existing SINGLE_DIP_REVIEW screens each selected real sector,
with per-product outcome and explicit periodDays=null. When the result had
zero or multiple isolated dips, the mutable run summary was the only
complete record. Only exactly one dip entered persistent mono history, so
a later TIC could overwrite measurements and the reasons that the
previous screen was unresolved.

This correction uses the existing append-only content-addressed unpromoted
receipt and CSV/JSON export, before cursor advancement. It retains all
observations, per-product outcomes, measured dip descriptors, source scope,
input hash, and explicit unknown period. It does not interpret zero dips
as independently adjudicated nulls, or multiple dips as a confirmed orbit.
Exactly-one-dip history is unchanged. No promotion or notification gate
changed; FAP/FPP/NFPP all remain unavailable. No new module or detector.

33/33 focused host tests passed (including new explicit synthetic receipt
regression, prior existing mono science, provenance, history, exporter,
phase/Rubble and exact real TIC15363900 receipt tests). Host BuildConfig
identity was generated as a non-production stub, and the unchanged exact
RawFitsCadence/isolatedDipEpoch/measureIsolatedDip declarations were extracted
from production solely to omit Android imports in JVM compilation.
No new physical or Android scan demonstrated by these tests.

# Observed harmonic alias exploration

Two isolated dip epochs only specify the mathematical aliases P = ΔT/k for positive integer k. They do not determine an orbital period or a minimum physical period. For TESS observing windows and actual coverage use [MAST](https://archive.stsci.edu/missions-and-data/tess), not nominal assumptions about interruption-free cadence. Extra independent sector timings can yield signed observed-minus-calculated values but are not sensitivity-qualified nondetections.

The former 200-index stop is removed from the observed workflow. The app preserves one recipe per pair containing the two epochs and shared archive product provenance, evaluates at most 25 aliases per displayed page and supports a direct jump to any positive representable k (Int). No unseen range has been analyzed. The selected starting index is saveable within the screen state; alias values remain deterministic from the input recipe. It is not a background survey and does not claim exhaustive coverage of the unbounded positive integers. Nominal illustrative previews are separate and expressly not observations.

The existing FITS regression keeps its original 1–200 timing test and checks the next 201–225 block separately; no index is ruled out solely by FITS coverage. Synthetic unit fixtures independently check contiguous pages and the integer representation endpoint.

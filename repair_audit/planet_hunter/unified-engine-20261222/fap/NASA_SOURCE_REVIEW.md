# Original NASA code and license verification

Public Kepler code: [NASA official GitHub](https://github.com/nasa/kepler-pipeline)
and [NASA Software Catalog ARC-16332-1A](https://software.nasa.gov/software/ARC-16332-1A).
Observed upstream HEAD f58b21df2c82969d8bd3e26a269bd7f5b9a770e1. GitHub
tree entries list 385 TPS and 671 DV files without API truncation. Downloaded
seven specific NASA MATLAB source files by commit from the original repository,
recomputed Git blob SHA-1 against the tree and recorded SHA-256/bytes in
`nasa-source-manifest.tsv`. This was a read-only inspection; no original
MATLAB source copied to SINTESYS or bundled into a new Android library.

* TPS `apply_wavelet_matched_filter.m` takes transit template and whitener
  inputs and produces correlation/normalization time series, whitened input
  and whitening coefficient output.
* TPS `compute_multiple_event_statistic.m` is the multiple-event statistic
  engine (not normalized BLS SDE).
* TPS `generate_tps_bootstrap_input.m` removes transit events, recomputes
  whitening and single-event statistics; captures correlation and
  normalization series separately, including deemphasis.
* TPS `compute_threshold_by_bootstrap.m` calls MES distribution convolution
  and uses a desired-tail fit/interpolation, separately recording whether
  interpolation was used; not a hardwired standard-normal FAP.
* DV `generate_histogram_by_convolution.m` operates on valid SES statistics,
  filters extreme events, invokes the joint 2-D convolution estimator,
  includes observed transit count. DV `perform_dv_bootstrap.m` controls
  choice of trial pulse and compatible configuration.
* DV `compute_false_alarm.m` computes false-alarm quantities for the
  distribution just defined. The result is conditional to those exact input
  statistic series and processing.

Original literature: [Jenkins et al. 2015 Appendix A](https://doi.org/10.1088/0004-6256/150/2/56), [Twicken et al. 2018 Kepler DV I](https://doi.org/10.1088/1538-3873/aab694), [Kepler DR25 TPS](https://doi.org/10.3847/0004-6256/152/6/158), [TESS data products ICD](https://ntrs.nasa.gov/api/citations/20205008729/downloads/EXP-TESS-ARC-ICD-TM-0014-Rev-F_v2.pdf),
and [Kepler DR25 catalogue completeness/reliability](https://doi.org/10.3847/1538-4365/aab4f9). The official TESS DV XML bootstrap
value is linked to the archived TCE, not a local Hunter BLS/TLS/GP/combined
score. The exact deployed TPS/SPOC preprocessing, signal masks, noise and
noise-tail population differ from this mobile architecture; no transfer is
scientifically defensible without a matched replay and validation.

**Access/licensing findings:** official [README at exact commit](https://github.com/nasa/kepler-pipeline/blob/f58b21df2c82969d8bd3e26a269bd7f5b9a770e1/README.md)
explicitly warns the source is not expected to build or run for a reader
because of third party dependencies/licensing and related complications.
Retrieved both original public license documents at the repository root.
[NASA Open Source Agreement 1.3](https://github.com/nasa/kepler-pipeline/blob/f58b21df2c82969d8bd3e26a269bd7f5b9a770e1/NASA-OPEN-SOURCE-AGREEMENT.doc):
requires preserving notices/appropriate license, source availability for
covered distribution, modification attribution and NASA nonendorsement;
contains contributor original-creation/rights language, warranty disclaimer
and larger-work separation conditions. No assumption of straightforward
compatibility with the Android distribution or any additional code license.
Specifically check each component/header and obligations before porting.
[MathWorks Limited License](https://github.com/nasa/kepler-pipeline/blob/f58b21df2c82969d8bd3e26a269bd7f5b9a770e1/MATHWORKS-LIMITED-LICENSE.docx):
sections 2 and 3 restrict use to conjunction with MathWorks products/internal
purposes, prohibit derivative/adaptation and third-party transfer absent
permission. Consequently do not copy/translate/ship MathWorks-licensed
materials or assume Octave supplies licensed components. These observations
are engineering license cautions, not legal advice. Only the original
document hashes/textual factual paraphrases are packaged; no restricted
source distribution.

The public historical Kepler SOC code does not establish access to current
TESS production SPOC source/build/configuration or all data dependencies.
This lot verified public source paths and original method, not runnable
NASA pipeline or official-code equivalence. The release-safe route is a
documented independent implementation of published mathematical methods
with license-reviewed components, original-reference numerical comparisons,
then independent end-to-end *local* calibration. Never claim NASA
certification/endorsement or inherit the NASA bootstrap number.

For combined detector calibration, the [LEO-Vetter TESS study](https://doi.org/10.3847/1538-3881/ae070a) supports paired noise-systematics
diagnostics and warns against inversion for asymmetric scattered light.
For joint multiplicity reasoning, see Westfall–Young maxT/minP as described
in [On permutation procedures for strong control](https://pmc.ncbi.nlm.nih.gov/articles/PMC3873102/), not blindly adopt
its permutation assumptions. The rank-max/union gate implemented here uses
paired target vectors and a separately frozen reference distribution,
requiring explicit null exchangeability and independent binomial validation;
no channel independence assumption, no surrogate-as-null inference.

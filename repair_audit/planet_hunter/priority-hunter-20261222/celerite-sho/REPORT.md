# celerite2 native SHO numerical integration feasibility (holdout not opened)

Reference: celerite2 0.3.2 (Foreman-Mackey; MIT), pinned official PyPI
source sha256 91a90900037ab6e179f653a12d8d0c49fef1d0e9292b0dd5d0aa40ba00018415.
https://celerite2.readthedocs.io/en/latest/api/c%2B%2B/ documents the original C++ interface;
https://doi.org/10.3847/1538-3881/aa9332 describes the semiseparable method.
The original C++ SHOTerm, factor and lower solve are called without changes.
Eigen is bundled by upstream and primarily MPL2. Build restricts to EIGEN_MPL2_ONLY.
If later shipping a binary, supply appropriate MIT attribution and Eigen source and notices.
No upstream headers or platform binaries are vendored here.

Wrapper returns covariance-whitened full RHS matrix and log determinant, allowing caller
to fit nuisance and transit templates in same covariance. 128 columns is a per-call batching
limit, not a search cap or row cap. Requires external caller memory accounting and cancellation
between batches. Does not fit hyperparameters or search/pick ephemerides. A fixed SHO covariance
and test template bank were selected before comparing outputs; no optimization on withheld B.
Check nonfinite, unordered, nonpositive diagonal and Q; failed nonlinear/factor solves return
unavailable instead of zero or a nominal score.
Avoid C++ upstream 0.3.2 term addition overload: source terms.hpp concatenates ac_ instead of
bc_/cc_/dc_ for left complex coefficient vectors. No combined kernels used in this experiment.

Executed GCC host shared C ABI, direct JNI shared library with official JDK21 headers,
Java source-launcher JNI invocation and original Python reference (Python 3.12.16,
NumPy 2.5.5, SciPy 1.17.0, Astropy 8.0.3, celerite2 0.3.2).
Eight synthetic comparisons across Q=.3,.5,1.3,8 and n=30,200,
including independently dense Cholesky oracle. Nine real A-only numerical comparisons
over 3 SHA-verified MAST FITS (54,479 accepted native cadences; masks: quality=0,
finite time/positive flux/positive error, relative flux normalized by median).
The two periodic test profiles are arbitrary fixed templates, not recovered planets.
Max real-FITS difference 8.29e-11 whitened RHS, 4.08e-10 log determinant,
3.29e-17 GLS coefficients, 2.04e-10 conditional log likelihood. Three malformed C ABI
inputs rejected. Actual host Java JNI 601 output values max absolute discrepancy 2.06e-12,
bad shapes and Q rejected. See comparison.tsv and jni-result.tsv.

The host required fetching JNI headers after compilation failed on missing jni.h.
The Android NDK was absent. Optional build recipe is UNEXECUTED, not a delivered APK library.
This evidence demonstrates genuine native numerical equivalence, NOT better blind-detection sensitivity,
NOT a valid noise model for these stars, NOT a calibrated FAP, NOT validation on a phone.
Do not activate production promotion based on these checks. Full nuance remains Python/JAX/tinygp,
with no Android jaxlib wheel; this is only an established native semiseparable primitive,
not a complete port. Any candidate selection must be on A and frozen before B, and must
demonstrate sensitivity without degradation of false-positive rejection. No changes were made to
SINTESYS application or scientific gates.

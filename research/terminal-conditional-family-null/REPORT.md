# Synthetic fixed-family Gaussian counterexample: same marginal matrices, different selected B tail

This is a falsification experiment, not an astronomical null-generator validation. It uses the geometry-only covariance matrices from db872e5 (three pass/dataset groups, three fixed reference models each). For every group there are two independent predeclared sets of 65,536 standard Gaussian vector draws. No synthetic astronomical observations are generated or treated as observations.

Let G_A and G_B be the conditional fixed-template Gram matrices and R_A, R_B their symmetric PSD square roots. The two stipulated joint Gaussian laws (A=R_A z,B=R_B w for independent z,w; A=R_A z,B=R_B z for shared z) have exactly the same marginal covariance matrices but different cross-section dependence. The latter is a mathematical example, not a physical model of TESS. No claim is made that either joint law is appropriate for Hunter or that the outcome-dependent A-selected roster behaves as a deterministic roster in real data.

At a diagnostic single-coordinate 0.01 Gaussian tail (not an engine decision threshold), an A-only argmax index has a B marginal exceedance probability exactly 0.01 under independent sections. Under arbitrary joint dependence the marginal standard normal law alone does not determine that event. A union bound for any fixed same-index A and B exceedance under independent sections is min(1,m×0.01²); under arbitrary coupling it is at most min(1,m×0.01). These are hypothetical finite-fixed-family bounds, not actual statistical calibration.

For the 70-clock white reference:
| Synthetic event | Independent replicate 1 / 2 | Shared latent example replicate 1 / 2 |
|---|---:|---:|
| B at A argmax exceeds | 628 / 644 | 25905 / 25569 |
| Any same-index A and B exceed | 408 / 442 | 21554 / 21076 |
| Any B exceeds | 29060 / 29047 | 29190 / 28911 |
| A argmax and its B exceed | 239 / 241 | 20925 / 20454 |

Each entry counts among 65,536 synthetic draws, not real targets. The marginal any-B event is nearly unchanged, while B at the A-selected coordinate differs drastically: about 1% in the independent construction, about 39% in the shared-latent construction. Pointwise Monte Carlo intervals at 97.5% are recorded to quantify numerical simulation error, not scientific uncertainty. All nine matrices and both replicates are reported. This demonstrates that two marginal geometry matrices do not suffice to establish a selected-terminal null law. The actual engine's adaptive rank generation, masking, residual continuation, controls, vetoes and source selection are not simulated here. No new threshold, no deployment, no actual FAP/FPP/NFPP.

Kotlin independently reproduces all 72 event counts on the predeclared 1,024 synthetic vector pairs per group from the first replicate. Python uses NumPy PCG64 with predeclared seeds, the unique symmetric PSD root, and independent arithmetic. Repeated Python and Kotlin outputs agree byte-for-byte. The synthetic input is reconstructed from the pinned Gram matrices and seeds rather than stored redundantly. No astronomical flux, protected data or production branch modification.

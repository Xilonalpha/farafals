# Held-out phase ranks: what they can and cannot certify
This audit does not enable FAP. The previous exact sign-randomization proof and the finite sign-departure bound are unchanged.

## Finite conditional result
Freeze a finite set of phase labels J, the period, duration, ephemeris uncertainty rule, data masks, matching/eligibility and the score algorithm before exposing confirmation flux. In the following theorem the context C contains the held-out observations, their coverage and ancillary discovery quantities, but not the selected discovery phase label D. For each phase label j let t_j be its held-out score at that same fixed context. Ineligible labels can be kept and return p=1 (or assigned the bottom score); dropping them requires the correct conditional reference distribution after that selection. Ties are retained.

Let Q be a reference distribution over the labels with known weights q_j at C=c, and define the weighted tail for observed label j:
`r_j = sum(q_k for k with t_k >= t_j)`.
Under Q the total mass of labels whose right-tail mass is at most x is at most x: order the distinct score levels from highest to lowest, and include only the complete initial levels whose cumulative weight does not exceed x. Thus the tail is super-uniform if the conditional law of D is Q. Dependence and overlap between phase scores do not enter this proof. If the true null law instead obeys
`Pr(D in A | C=c) <= kappa * Q(A | c) + delta`
for the nested tail events A, then `p_j = min(1, kappa * r_j + delta)` is conservative. For alpha < delta the procedure does not reject. For alpha >= delta apply the bound at x=(alpha-delta)/kappa. A pointwise likelihood ratio cap on the selected phase implies the event cap with delta=0, but only the nested tail events need be controlled. None of these are presently justified for astrophysical phase labels in TESS.

## Exact designed control, not a discovery p-value
Generate an independent uniform pseudo-phase on the frozen grid, after the reference score map is defined. The conditional law of that assigned label is uniform by design; this can verify implementation and tie handling exactly, even with temporally dependent flux. Do not equate this designed label law to the distribution of a phase selected by searching discovery data. A real positive ephemeris is never a random pseudo-phase. An off-transit control excludes phase regions and must record what it excluded; it estimates only engineering placebo behavior, never a calibrated discovery error.

Counterexample: a persistent nonplanetary artifact chooses a uniformly random label U from K, drives the discovery phase D=U, and produces the unique highest confirmation score at U. D is exactly uniform marginally, yet its nominal rank is 1/K in every null trial. For K=128 that appears to pass 1% in every trial. This example does not require independence of sector noise and illustrates why estimates of marginal phase balance or use of distinct sectors are insufficient.

## Resolution and next observational gate
For a uniform reference and no ties, the smallest nonrandomized tail is 1/K. K>=100 is necessary for the nominal 1% grid; if kappa=1.2 and delta=.002 then K>=150 is necessary, before ties or multiplicity. Counting more labels does not create independent null experiments or justify either constant. Report the exact tie count, masks, support and grouping separately from rank; a finest grid is not a guarantee of effective phase discrimination.

Use this audit to find unmatched phase coverage or persistent signal mimics before fixing an externally comparable null protocol. If estimating actual selected-phase error, require pairs that repeat discovery and fixed-ephemeris confirmation on independent or explicitly modeled units, adjudicate null membership (including nonplanetary astrophysical and instrumental mimics under the intended null), and reserve a disjoint population for verification. A separate restricted domain can be considered, but freeze it without seeing confirmation scores and account for multiple targets before release. Do not pool dependent phase controls as if each were a new observation.

## Primary sources and originality
- Hemerik and Goeman, permutation-rank framework and exactness assumptions: https://doi.org/10.1007/s11749-017-0571-1
- LEO-Vetter, transit-model comparisons across phases are already used for TESS vetting: https://doi.org/10.3847/1538-3881/ae070a
- Yuan and Shou, rigorous truncated shifting for correlations under stationarity, a different null and test: https://doi.org/10.1371/journal.pbio.3002758
- Kunimoto et al., documented TESS instrumental/astrophysical false alarms and inversion controls: https://doi.org/10.3847/2515-5172/acb149
No priority claim: the conditional weighted-rank argument and likelihood transport are standard, applied here to the SINTESYS detection/confirmation split. The observational phase scan is an engineering check, not a certified maximum 1% FAP.

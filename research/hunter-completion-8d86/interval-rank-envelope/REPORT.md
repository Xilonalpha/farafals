# Conservative interval envelope for synchronized terminal ranks

**Mathematical feasibility only, not a change to the original frozen protocol.** The previous prospective synchronized-rank method requires comparable, complete joint score vectors and an exact exchangeable/invariant joint null law. In practice some adaptive lanes are unresolved, not measured zero. Motivated by the worst-case randomization p-value principle in [Randomization Inference with Sample Attrition](https://arxiv.org/abs/2507.00795) and the finite-group rank framework of [Hemerik and Goeman (2018)](https://doi.org/10.1007/s11749-017-0571-1), this is a pointwise conservative envelope of the existing synchronized rank statistic, not an asserted new astronomical calibration method.

## Proof of interval domination (no lane independence or random missingness assumed)

Suppose a complete, comparable matrix has n rows and K fixed lanes, each with a total score order (higher is more extreme). For every cell suppose a certified interval [l_ij,u_ij] contains its true score x_ij. For row i/lane j the complete inclusive rank is r_ij=1+sum_{h!=i} I(x_hj >= x_ij). Define lower rank a_ij=1+sum I(l_hj >= u_ij) and upper rank b_ij=1+sum I(u_hj >= l_ij), both over h!=i. Each indicator is bounded pointwise, so a_ij <= r_ij <= b_ij. The candidate combined statistic q_i=min_j r_ij is therefore bounded by A_i=min_j a_ij and B_i=min_j b_ij.

The complete global inclusive rank is G_i=1+sum_{h!=i} I(q_h <= q_i). Because U_h=B_h<=A_i implies q_h<=q_i, and q_h<=q_i implies A_h<=B_i, the enclosure is

    L_i = 1 + sum_{h!=i} I(B_h <= A_i)
    U_i = 1 + sum_{h!=i} I(A_h <= B_i)

and L_i <= G_i <= U_i for each possible complete matrix. Moreover at most t rows have inclusive lane rank <=t for any integer t (including ties); the set of rows with q_h<=q_i is a union of K such sets, each of size <=q_i. Therefore G_i <= K q_i <= K B_i. We may tighten the upper bound to min(U_i,K B_i). This refinement was derived solely from the rank identity on mathematical examples, not retrospectively fitted to astronomical outcomes. The initial (looser) script/result are retained.

For exact cells, all bounds collapse to the existing complete statistic. On fully unknown cells use formal unbounded endpoints, NOT a zero or structural absence; structural absence is an exact ordered bottom only when proven. Wrong/unverified row/lane identities or incompatible campaign scopes cannot be represented by an interval: the prerequisite of a fixed complete comparable matrix fails. The enclosure need not be sharp. For every fixed completion its upper rank is at least the complete rank; hence, **if** the original complete synchronized-rank p-value G_i/n is super-uniform under the independently justified null, its upper envelope is also super-uniform, even for informative missingness. The converse is not true. This proves an inequality and does not establish a null law. No dependence between lanes is factorized, no arbitrary score scaling, no selection-specific threshold changed.

## Executed finite mechanics

Exhaust all 6^6=46,656 interval matrices on 3 rows/2 lanes with scores in {0,1,2}, and all one million complete score matrices consistent with those intervals (3,000,000 anchor comparisons). All containment checks pass; all 729 fully specified matrices agree exactly including ties. In 1,224 interval/anchor cases the tightened upper envelope still exceeds the largest feasible rank within this finite domain (initial loose bound 3,534); therefore it is explicitly conservative, not sharp. A one-lane isolated top anchor with one unknown control originally yielded a vacuous 3/3 upper rank; the proof-based union cap gives 2/3. Fully unknown matrices give the vacuous upper rank n/n; structural bottom remains distinct from a measured zero. Malformed bounds, absent lanes and unverified astronomical scopes fail closed. These are exact finite tests of the mathematical mechanism, never observations or scientific acceptance.

## Remaining scientific gates

This can avoid inventing values if a future *qualified* null orbit has incomplete but **bounded, correctly identified** lanes. It does not repair the missing common row/lane contract of the three incompatible public Hunter runs, certify a single present astronomical null, increase measured independent sample size, estimate FPP/NFPP, or prove equal-FAR sensitivity. No current FAP is returned. The original 97.5% criterion, protected populations, production and terminal statistic remain unchanged. Adoption requires a separate protocol decision, independently justified joint null law and verified comparable lane contracts.

Reproduce `python envelope.py` and compare the integer result. This proof is deliberately not run on the historical unqualified 9,978 scoped pairs or the protected frames.

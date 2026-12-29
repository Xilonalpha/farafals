# Set-valued synchronized terminal rank: exact research mechanics

The preceding observed-vector audit (1f0711c) found that combining
separate A and B stage maxima would splice unrelated clocks in 12 of
21 multi-route finite families. A route-aware comparison must preserve
the joint evidence vector and the adaptive search inside each row.

Let m be the number of rows of a **certified exchangeable null orbit**
(including the observed anchor). The lanes and coordinate dimensions
are fixed before seeing the results; each row/lane has a finite set
of actual same-route vectors, or an explicitly verified structural
absence. Unresolved data are rejected. For vector x in lane l of
row i define

    r_l(x) = #{ j : there exists y in row j, lane l, with y >= x
                    in every coordinate }.

Each row receives the minimum r_l(x) over all its own actual vectors
and declared lanes; structural absence contributes the worst m.
This never combines an A maximum and a B maximum from different
orbits/clock routes. Equality is inclusive, and no independence of
routes, coordinates, models or lanes is presumed. To account for the
adaptive minimum, define the final inclusive integer rank

    R_i = #{ j : minimum_j <= minimum_i }.

**Finite-sample argument, conditional on the contract:** for any
realized set matrix, at most k rows can have R_i <= k. The mapping
from input rows to R_i is permutation-equivariant. If the rows really
are exchangeable under the entire joint null experiment,
P(R_anchor <= k) = E[(#{i:R_i <= k})/m] <= k/m.
This is rank mechanics, not a proof of astronomical exchangeability.
Each vector's dominance count is preserved if every row's finite
set is replaced by its maximal frontier; dominated own-route points
cannot reduce their row minimum. Thus the previous numeric frontier
theorem applies to this comparison. Importantly, the ranking still
requires a complete predeclared family, explicit absence semantics
and an actually qualified joint null law. For an ordinary scalar
singleton per lane this reduces to the previous synchronized
inclusive scalar ranking.

The two independent implementations (Python and Kotlin/JVM, compiler
2.0.21, target JVM17) implement the same contract with separate
mechanical oracles. Scope guards reject actual astronomical receipts.
No APK, dependency or application code is changed, and no FAP field
is enabled. This is a bounded prospective research alternative, not
a change to the user's frozen scientific acceptance criteria.

Results, exact parity:
- 4095 finite three-row/two-lane route-set matrices exhaustively
  checked; all-absent case rejected.
- 24570 row permutation checks.
- 4095 dominated-route addition/removal checks.
- 4095 scalar singleton special-case comparisons.
- Equal positive/negative zero ties both preserved.
- In the 27 equally weighted synthetic finite-orbit anchor/draw tuples,
  final rank counts [5,6,16], which satisfy the inclusive rank property.
- Six fail-closed cases include real unqualified scope, missing lane,
  unresolved lane, nonfinite vector, dimension mismatch, and empty
  purported finite set.

Both result JSONs are byte-identical with matrix digest
cc4ba52b7dd0350276b287d90bb1f20c48574ed0c9b4bcc326b6f73fb04cc444.
The signed-zero test was explicitly checked in both implementations.
The tests involve abstract integer/vector data only, no synthetic
photometry or astronomical observation. FAP remains null; FPP/NFPP
are separate and unresolved.

This provides a mathematically valid conditional same-route ranking
mechanism for future full-family work without selecting arbitrary
weights or combining correlated probabilities. It cannot certify
the actual 3 public regressions as nulls, cannot make their incomplete
lanes complete, and does not demonstrate real sensitivity or
exchangeability. The reference implementation is deliberately direct,
not performance-qualified for a 10,000-row archive; scalable support
and full scientific relevance require the independently qualified
null experiment that still does not exist. The existing frozen
97.5% standard and all protected-cohort restrictions remain unchanged.

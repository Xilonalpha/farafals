# Observability mismatch in actual fixed-A phase controls

Using only the previously verified 95 real worker route receipts and
their corresponding A-only known-clock timing-overlap audits, check
all 285 original B control phases against their own fixed primary
clock. The two exact source hashes and a predeclared diagnostic plan
are included. Every event joins by original cycle, center, hit and
retained-row count. No new search, photometry, catalog request,
ephemeris fitting, control choice, threshold or source selection.

In an exchangeable phase null generator, differing observation
opportunities can change the distribution of an accumulated
transit statistic even when underlying noise has the same law.
Counts and multisets here are descriptive comparability checks,
not necessary or sufficient conditions for every possible valid
conditional randomization method. A valid method could explicitly
condition on or model varying opportunities, but no such equivalence
is demonstrated by these original controls.

| Comparison | controls / 285 |
|---|---:|
| Same covered-event count as primary | 71 |
| Same sorted retained-row-count multiset | 6 |
| Same sorted (retained, raw, flagged) row-count multiset | 4 |
| No possible A-catalog overlap in control windows | 144 |
| Same covered count and no possible A-catalog control overlap | 34 |
| Same retained count multiset and no possible control overlap | 3 |
| Same raw/retained/flagged multiset and no possible A-catalog overlap in either primary or control | 0 |

38/95 routes have zero of their three controls with equal covered
event count, and only 2/95 have all three equal. The covered-event
difference (control minus primary) ranges from -5 to +4. Five
phase controls have no coverage. The distribution is not an
independent sample: a pair of route masks or phases may overlap,
and a known event may itself be the primary orbit. A-only possible
overlap is conservatively evaluated with the existing timing model;
no physical attribution or source absence is inferred.

There are 109 original control-hit phase instances, 25 of which
have equal covered count and 3 equal raw/retained/flagged count
multiset. These numbers do not estimate false alarms, since
overlap, source and observation dependencies are not resolved.
No gate is modified and no "matched" subset is operationally
selected. The results show why a simple inclusive phase
permutation/rank over these three controls cannot be called a
verified astronomical null distribution without explicit
observation/noise conditioning and independent calibration.

The two complete output executions are byte-identical.
The archived development observations are used only as evidence
about the current controls; they do not supply certified nulls,
calibrated FAP, FPP, NFPP or equal-FAR sensitivity. No protected
data accessed, no production or APK changes.

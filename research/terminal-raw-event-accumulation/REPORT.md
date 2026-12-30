# Fixed-clock cumulative evidence from the original B event words

This measures the specific limitation of individual-event recurrence gates:
a phase may contain an individual supported event without a positive
cumulative signed deficit, and vice versa. NASA's [TPS bootstrap technical
report](https://ntrs.nasa.gov/citations/20170008794) distinguishes single and
multiple-event matched-filter statistics and requires correlated-noise
characterization. Here we retain Hunter's original observed event deficit
D_i and screening variance v_i (including original within-event inflation),
not NASA SES/MES, not adjusted depth and not an independent-Gaussian score.
Only events with >=2 rows in the exact captured B clock are included.

For fixed weights one, D=sum D_i; hypothetical diagonal-standardized score
is D/sqrt(sum v_i). Under arbitrary joint correlation *if* the marginal
scales s_i=sqrt(v_i) were correct, the SD of D is at most sum s_i (triangle
inequality in L2, tight for comonotone errors), and at least
max(0,2 max s_i - sum s_i) by reverse triangle inequality. Compare
D/sum s_i to the diagonal-case value, keeping all signs; this is a
conditional scale diagnostic at two covariance possibilities, not a
calibrated or uniformly ordered statistic. It is not a conservative
p-value. Where the lower SD bound is zero, a finite two-sided standardized
bound cannot be certified from these scales alone.

All 100 distinct captured gate receipts in B, 400 phase slots: 395 measured,
5 missing, 9,586 covered event instances. 95 routes have all four primary/
control phases measured, 67 have at least one original control hit; 28 do
not. On 36 of those 67 control-hit routes the primary outranks **all three
controls** under both cumulative-scale formulas. 39/67 outrank controls
by individual peak; the diagonal and individual-peak ordering decisions
differ in 17/67. Among non-control-hit routes, 21/28 primary scores outrank
all controls under both formulas. These are diagnostic orderings, not new
acceptances. The unchanged covered/supported/control count condition for
repeat holds in only 5/95; no morphology/astrophysical vetting is bypassed.

49/395 measured phases have a negative total deficit despite at least one
individual supported event; 66/395 have positive total deficit but zero
supported individual events. In 124/395, deleting just one covered event
can change the sign (both positive and negative leave-one-out totals).
374/395 have zero lower SD bound from marginal scales alone. The fixed
reference scores thus identify a measurable difference in what the
individual gate and cumulative method respond to, but also why no
unmeasured inter-event covariance or null calibration can be assumed.
No claim that the 36 routes are genuine planets, that replacing the
control rule is safe, or that statistical power improves at equal FAR.

The exact same raw event bytes are verified against actual original worker
SHA. Python Decimal (60 digits) and independent Kotlin/JVM17 agree on all
395 measured phases and all six computed quantities, max absolute numeric
error 4.263256414560601e-14; two deterministic executions. All selected
clocks are existing actual A-sealed paths; multiple routes share FITS,
windows and clocks, so these counts are not independent population sizes.
This does not require opening protected data, modifying production, running
a new search, or adding a threshold. FAP/FPP/NFPP remain unavailable.

Reproduce from the previously recovered evidence directory: `python
terminal-raw-event-accumulation/audit.py`; compile Accumulate.kt (Kotlin
2.0.21, target JVM17), run against locally generated LOCAL_INPUT.tsv.
RESULT SHA d374660d79f897632ce2e03c3dc2a049b438b64bf7aa97e3c99c976fda61dc4b;
KOTLIN SHA 04e11f869082b5a90dac173a451387d073d7bea9ac8d551a5317a41cdc2d7bc9.

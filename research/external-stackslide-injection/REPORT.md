# Independent published injection benchmark: do multiple engines justify their cost?

Sources: the public [Eumemic transit-search project](https://github.com/eumemic/exoplanets/tree/e2eee928fd621f75c1621f6b4206d34bb222ae59), original [nearby injection table](https://github.com/eumemic/exoplanets/blob/e2eee928fd621f75c1621f6b4206d34bb222ae59/validation/injection_recovery_snr10_n300.csv) and [all-sky injection table](https://github.com/eumemic/exoplanets/blob/e2eee928fd621f75c1621f6b4206d34bb222ae59/validation/injection_recovery_allsky_snr10_n700.csv). This is an external project, not NASA validation of Hunter. The underlying data are nominal SNR 10 injections into real light curves. The published project uses a different search, preprocessing, selection and vetting procedure from Hunter. Source data and code licensing are described by that project; here only original aggregates and our analysis are stored.

All 900 nearby rows form precisely 300 distinct matched injection keys, one per host and with three distinct method results per key. Exact matched detection at the external project's reported threshold:

| Method | period hit | detected | median seconds |
|---|---:|---:|---:|
| coherent | 180/300 | 92/300 | 17.45 |
| stack-slide | 185/300 | 88/300 | 8.85 |
| semi-coherent | 155/300 | 78/300 | 4.20 |
| union of all three | — | 97/300 | not measured |

The union adds just five detections over coherent alone (1.67 percentage points), not 92+88+78 independent recoveries. 70 detections are shared by all three,21 by exactly two,6 by exactly one. Coherent vs stack-slide has 6 versus 2 discordant detected pairs, giving conditional two-sided exact sign p=0.289 if those pairs were independent. Stack-slide is nearly twice as fast at the reported medians, but these are not Android timings and equal false-alarm rate has not been demonstrated. Only seven injections are below 100 ppm; each engine detects one in that stratum. No reliable weak-signal completeness claim follows. Full depth bin and pair results in RESULT.json.

The second table contains 700 executions but only 300 distinct exact injection keys/hosts:100 unique once,200 repeated three times. Two repeated keys change detection and seven change period-hit status. The original 300-record pilot yields 63/300 detections and 170/300 period hits; all runs' union yields65/300 and177/300, but this union is post-adaptation and not an independent trial. Python and independent JavaScript grouping agree on all core counts. The Python result is byte-identical across two executions.

The external project's [false-alarm classifier documentation](https://github.com/eumemic/exoplanets/blob/e2eee928fd621f75c1621f6b4206d34bb222ae59/validation/false_alarm_classifier.md) explicitly states that the complete list of 399,361 second-sample searched stars is absent from the classifier input. Its published selected events and denominator totals cannot establish target-level independence, source adjudication or exact Hunter observational coverage; the classifier scores are not probabilities, and the original star-held-out data overlap was corrected only for scored rows. Inverse flux is not an empirically validated exchangeability transformation here. The published result cannot supply a certified 10,000-unit Hunter null roster or be transferred to Hunter's FAP.

**Decision:** published paired evidence supports a speed/sensitivity trade-off, not unqualified superiority of a union or replacement of Hunter. The previously tested alternative remains experimental and no production or threshold change follows. The actual next step remains an independent, eligible observation population, with full physical identity metadata and whole-family terminal outcomes. No protected membership comparisons or targeted queries were executed. FAP/FPP/NFPP remain unavailable.

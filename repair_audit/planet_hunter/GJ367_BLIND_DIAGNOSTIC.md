# GJ 367 b and a frozen blind 0.20–0.35 d band

[NASA PSCompPars](https://exoplanet.ipac.caltech.edu/overview/GJ%20367)
lists GJ 367 b around TIC 34068865 with period 0.3219226 d. Before inspecting
flux we chose the earliest adjacent nonambiguous native-120 s pair in the
complete [MAST CAOM](https://mast.stsci.edu/api/v0/) exact-TIC TESS query:
sector 35 discovery, 36 holdout. The archive filenames and SHA-256 are pinned.
No fit uses the reference period; it is checked against the discovery maximum
only after fitting. A fit is tested at its frozen epoch on B plus +1/8-cycle
and standard +1/4, +1/2, +3/4 controls. Validated FITS timestamps must show
disjoint chronology. No production alert or FAP activation.

    python3 repair_audit/planet_hunter/replay-gj367.py /tmp/gj367 --kotlinc /path/to/kotlinc

Grouping/native results on the same pair are correlated sensitivity checks,
not two independent discoveries and not calibration.

Observed grouping compresses 13,829/16,090 clean native samples to
3,458/3,219; grouped discovery does not return a period (one event).
The native discovery peak is 0.3219548998 d versus archive 0.3219226 d,
196.76 ppm, SDE 12.255, and supports two events (below the current minimum
of three). The frozen S36 prediction supports 7/69, **CONTROL_ALERT** (one
standard off-phase hit); independent +1/8 shift supports 1/70 and also
CONTROL_ALERT. Thus the real ultra-short period is recovered descriptively
on A, but the B check fails. Do not equate 7 matches with an alert-ready
candidate or infer a probability from the controls.

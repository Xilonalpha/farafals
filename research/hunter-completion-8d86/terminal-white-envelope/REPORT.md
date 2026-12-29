# A search surface: compare the two native objectives without modifying Hunter

The previous all-route reconciliation makes the score units explicit at
each selected geometry. A nonlinear remapping of a selected winner
need not equal maximization of the remapped objective over every
evaluated template. To check this distinction, this bounded experiment
uses only the same three previously admitted public regression inputs
and the 48 existing native fixed periods, no new observation or period.

The original vendored Astropy BSD-licensed C source, `app/src/main/cpp/astropy/bls.c`
SHA c278224544ab517de9089183779de5dec7e6e3137ad7d68ac1744be1cb3fda56
(Git blob 16bd0ed655a418185be116290dd740474b44761d), implements objective
1 for likelihood and objective 0 for depth SNR. Both use the same
phase/duration enumeration, fitting and dip-side constraint (source
lines 15–38 and 195–252). The original bridge passes exactly one fixed
period, 25 durations P*(i+1)/256 and oversampling 10; this experiment
retains these, including the original implementation's phase handling
and all exact original prepared inputs. No orbital clocks are optimized
from B. The two-level conditional gain is squared SNR, with the
out-of-transit level fitted, as previously reconciled. This is not
a change to the production objective or a new search.

## Results

- All 48 actual archived native fixed trial periods replayed. Exactly
  2,929,200 original window opportunities, 2,863,224 finite-information
  windows, 976,778 eligible dip windows. These are dependent evaluations,
  not independent statistical experiments.
- Original seven binary64 words **336/336 exact** versus the archived
  real JNI return. Python independent original-order enumeration and
  the unchanged vendored C function called with its existing SNR objective
  agree for **48/48 complete per-period maximum Q values**, maximum
  absolute discrepancy 0.0. Host GCC 14.2.0, flags
  `-O2 -ffp-contract=off -fPIC -shared`; not Android JNI execution.
- Geometry changes in only **2/48** fixed trial winners. TIC231717326
  pass 1 rank 9: Q 14848.9613 → 14876.1765 (+0.18328%);
  start/width [1122,180] → [1138,150]. TOI-270 pass 1 rank 7:
  Q 889.2917 → 892.5632 (+0.36788%); start/width
  [344,50] → [351,40]. Neither changes the highest-ranked native
  period among its own 12 visited trials. The other 46 geometries and
  Q maxima remain exactly unchanged. This does not demonstrate a
  sensitivity advantage or justify switching the live objective.
- All **10 original Kotlin grids, 41,749 period words and 532,324,291
  finite windows** verified by raw source digest. The monotonic
  W*SR² transform preserves all 10 period maxima and their original
  ordinals. The transformed big-endian word digest is retained per
  grid; transformation is reproducible from the already archived raw
  words. No structural empty or nonrepresentable status was converted
  to a finite score.
- Both original coherent local captures retained separately, 31 frequencies
  and 15,872 finite templates, their reported separate-baseline Q
  maxima unchanged.

Both Python and native parity result files reproduced byte-identically.
For reproduction, copy the exact vendor source above to
`terminal-white-envelope/vendor-bls.c`, compile the host shared
library using the flags specified above, and run `replay.py` and
`native_parity.py` with the same original evidence directories as the
previous white-information reconciliation. The shared library and
original FITS are not duplicated in the repository.

The results complete the *observed A-local numerical envelope* for
these actual fixed searches. They do not prove that the searched
opportunities form an uncensored universal adaptive family. In
particular B has only been evaluated at original A-nominated clocks,
not the two alternative SNR geometries. No ranking changes, new B
fits, FAP/FPP/NFPP, protected access, or scientific conclusion about
untested sensitivity are authorized by this experiment. A true null
law for the complete adaptive pipeline remains essential.

Scientific references: [Astropy BLS objectives](https://docs.astropy.org/en/stable/timeseries/bls.html),
[Kovács, Zucker & Mazeh 2002](https://arxiv.org/abs/astro-ph/0206099).

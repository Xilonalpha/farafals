# TOI-270: external batman reference and EXOFASTv2 handoff

The released Linux x86-64 CPython 3.12 `batman-package==2.5.3` wheel was executed on the identical TIC 259377017 TESS SPOC FITS used by the earlier audit: sector 30 (16,436 accepted native rows) and sector 32 (17,608). The two sectors postdate the discovery parameters, but are **the same data as the prior SINTESYS replay**, not new independent observations. This is independence of the transit implementation, not a second detection, FAP test, or validation of a free multiplanet posterior.

Only the reference flux kernel changes: the same historical orbit tuples, circular assumption, limb darkening, 120 s exposures, sideband baseline, per-planet omit-one comparison, and fixed ±0.32-day controls are retained. The official batman package computes a single opaque disk per planet; effects can be added only if their projected disks do not intersect on the stellar face. The runner explicitly refuses potentially intersecting silhouettes using a bound on between-node displacement and tests that refusal with coincident synthetic trajectories. Temporal concurrence without geometric disk overlap does not double-count area. No retained nominal event had simultaneous occultations; this run does not establish fully overlapping-transit accuracy. We compare 33 and 129 batman uniform exposure samples, not equal nodes to the original quadrature.

| Sector | b ΔWSS | c ΔWSS | d ΔWSS |
|---|---:|---:|---:|
| 30 | +96.1675 | −1061.4710 | +100.6310 |
| 32 | +40.6881 | −1265.6420 | +124.9049 |

Positive means the same fixed template reduced weighted squared residuals. The external replay reproduces the direction of all 18 event-set aggregates and the failure of every nominal c window; the latter is not evidence that planet c is absent. Maximum measured change when refining batman exposure sampling was 2.240 ppm. Every shifted control aggregate worsened the fixed prediction. Full receipts include original and external results and exact product hashes.

## EXOFASTv2 execution and licensing

- [EXOFASTv2 upstream pin 9c74786: source license](https://github.com/jdeast/EXOFASTv2/blob/9c74786abca44180d6bd33251834e40d3a27bec4/LICENSE): BSD-3-Clause permits source/binary use and redistribution with notices/disclaimer and no implied endorsement. That is not a license grant for the separate proprietary IDL runtime. [Upstream installation](https://github.com/jdeast/EXOFASTv2/blob/9c74786abca44180d6bd33251834e40d3a27bec4/README.md) provides a precompiled SAVE program with a no-paid-license VM mode on supported desktops; [NV5](https://www.nv5geospatialsoftware.com/Support/Self-Help-Tools/Help-Articles/Help-Articles-Detail/the-idl-virtual-machine) requires registration to obtain the installer. Neither IDL nor GDL is installed here. Running upstream's shipped `examples/hat3_nolicense/fithat3.sh` actually exited **127, `idl: not found`**. The upstream README describes an unverified GDL example and compatibility gaps; that alternative is not equivalent to the official reference. No EXOFASTv2 fit ran and no Android support or redistribution right for IDL was established.
- The [batman upstream repository](https://github.com/lkreidberg/batman), [reference paper](https://arxiv.org/abs/1507.08285), and `LICENSE.txt` inside the exact wheel identify GPLv3, not BSD. Paid use/distribution is not inherently barred, but distributing a GPL-covered combined app requires review of corresponding-source, notice, and licensing obligations. Nothing from either program is bundled in SINTESYS; the experiment imports an independently installed Linux package. No third-party binary or source was added to the APK.
- `prepare-exofast-toi270.py` exports the same independently hash-verified input rows as three-column BJD_TDB, normalized flux, and normalized error, matching the official transit-file format; both exports were round-tripped. This is data handoff, not a runnable science fit configuration: matching EXOFAST transit model assumptions/priors and actually running the joint desktop fit, diagnosing convergence and comparing identical holdout metrics remain unverified.

## Reproduce

From this directory, with Python 3.12, NumPy, Astropy, and the pinned external package. FITS may be reused from the prior test or downloaded by its pinned MAST reader.

```sh
python -m pip install numpy astropy batman-package==2.5.3
mkdir -p /tmp/toi270
python replay-toi270-batman.py /tmp/toi270
python prepare-exofast-toi270.py /tmp/toi270 /tmp/exofast-input
```

Receipts: `evidence/toi270-batman-2.5.3.json`, `evidence/toi270-exofast-input-receipt.json`. This is a research-only audit; no circuit for Android execution or on-device reference fitting was introduced.

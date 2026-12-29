# S97 conditional finite-stamp PRF response of the exact public neighbour

Four required official calibration models (camera 4, CCD 1, rows 1/513
and columns 45/557, start_s0004 grid) were located in the original MAST
directory index and each retrieved exactly once, HTTP 200. Exact model
bytes and URL/SHA-256 receipts are retained. The S98 directory request
timed out with no bytes; no immediate retry or new photometry followed.
The four model files lack declared CHECKSUM/DATASUM in both HDUs, as
earlier official model products did; absence is reported, not equated
to checksum validation. Existing pinned original audit functions verify
physical grid WCS, layout, data validity, and all 324 model and 324
uncertainty planes. Detector identity is bound by the official service
path where the FITS headers omit it.

The original discrete finite-stamp envelope algorithm is reused exactly
from the repository, not a new interpolation algorithm. Its frozen
bounded application evaluates the already propagated nominal positions
of TIC 231717326 and the newly exact catalogue neighbour TIC 231717328,
using the exact eight-pixel aperture of the original S97 light curve.
The two still-unresolved RAWX and RAWX+44 alternatives are evaluated
consistently for both stars and mask; all 81 interleaved phase planes
are included per source/alternative. No source-specific subpixel phase
is selected retrospectively. The model's in-stamp normalization does not
certify the true integrated flux, including tails outside the 13×13 stamp.

| conditional coordinate variant | target capture range | neighbor capture range | neighbor illustrative model-error box |
|---|---:|---:|---:|
| RAWX | 0.47518–0.80139 | 0.25529–0.73730 | 0.21850–0.79203 |
| RAWX+44 | 0.47459–0.80215 | 0.25538–0.73776 | 0.21883–0.79202 |

The target FLFRCSAP=0.79740655 is contained by both model envelopes.
This is a sanity comparison only, not calibration of the real PRF.
The nominal S97 required capture×eclipse product from the exact TESS
band catalogue and measured SAP depth is 0.4351575. Using the largest
finite-model neighbour capture, the intrinsic eclipse must be at least
0.59021 or 0.58984 depending on the RAWX alternative. Using the largest
illustrative model-error box gives approximately 0.54942 in both cases.
These are conditional feasibility values, not certified lower bounds
for real astrophysical depth. A deep eclipse remains possible in the
flux model; the official event-specific SPOC PRF fit favors the target
position. No neighbor is excluded, no orbital event is promoted, and no
FAP/FPP/NFPP is inferred.

The exact out-of-stamp flux and actual time-dependent pointing/PRF
uncertainty are still unresolved. The model variants span both plausible
column conventions rather than assert one without proof. No S98 result
is fabricated and no broader population is accessed. Two script runs
are byte-identical. The original source functions are identified by their
SHA-256 in RESULT.json, already present in the repository; the wrapper
selects those pure functions without invoking previous live runners.

Source: https://archive.stsci.edu/missions-and-data/tess/data-products.html
and the exact model URLs in the receipts, with the original official
instrument handbook and archived PRF documentation.

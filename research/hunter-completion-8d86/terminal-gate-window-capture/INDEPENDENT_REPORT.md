# Byte-exact independent reconstruction of visited B gate operand digests

Source candidate 2d297d17769f35006079b0eaa8199f0525e77feb.
Use the exact original authorized TOI-270 B prepared rows (28,918)
and all 66 fixed-A clock geometries already in the archived evidence.
No new observations or fit, no B timing optimization, no changes
to the actual app source, gate, threshold, or scientific protocol.

An independent scalar Python implementation reconstructs the
original phase memberships, outside robust baseline/noise, amplitude,
lag-one rho, per-event hit count, deficit, variance and inflation
using original operation order; it packs the exact 77-byte event
operands and hashes by original event iteration order. Compare
against the optional capture in the actual source-extracted Kotlin
functions and collector, not against another Python projection.
Coverage/hits, finite counts, min/max ratio IEEE words and SHA were
compared independently at each original phase.

All 264/264 complete phase digests (66 clocks × 4 phases) and all
**7,653 actual event operands**
including 7,647 covered events and six singleton windows matched
byte-exactly via SHA-256. All original archived counts, event
cycle, retained rows, signed deficit and threshold also agree.
The 264-row Kotlin and independent Python TSV files are byte-identical:
SHA de2be27cd96f7bed2439cca05e0a10c3a74d337cf1631904bc787a4f74c3b7f2.
A second independent Python execution is identical. No raw photometry
is copied into this repository; the previous preparation script
reconstructs the exact local input from previously conserved evidence.

Full actual app and unit Kotlin compiled successfully in
[run 52576877726, job 162683284307](https://github.com/Xilonalpha/farafals/actions/runs/52576877726/job/162683284307)
on the exact candidate above, 22/22 focused tests plus the prior
terminal gate regression passed; no APK, provider request or protected
data used. This confirms the live research rank path source and its
compact byte provenance; the full replay of actual Android worker,
other unvisited lanes, independent null law, FAP/FPP/NFPP and
equal-FAR sensitivity remain scientifically unresolved. No
operational probability enabled.

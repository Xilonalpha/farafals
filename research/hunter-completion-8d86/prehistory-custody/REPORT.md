# Repair raw candidate custody for all explicit unavailable field outcomes

On the exact prior real app worker outcome for public TIC 231717326,
the archived candidate is a TCE redetection, not a discovery. The raw
candidate receipt SHA 900f798c… has a valid nested original byte digest,
same A/B product metadata, orbit, target, pass, no probability, and
`TIC_COORDINATES_UNAVAILABLE`. The two actual pixel downloads failed.
The original terminal reported PREHISTORY_CANDIDATE_RAW_SCOPE_UNVERIFIED.

Source-level cause: HunterAutonomousVetting.kt lines 111–125 can produce
three distinct unavailable outcomes without a catalogs array.
HunterTargetOutcomeReceipt.kt previously recognized only the generic
exception status, discarded the other two, and omitted explicit unknown
crowding/roster fields. Its raw proof comparison also required an array
even when the two original receipts both explicitly reported unknown.

The research-only patch accepts precisely the three producer outcomes
with absent or null catalogs, rejects contradictory arrays and unknown
statuses, preserves explicit unknown fields, and matches two explicit
unknown rosters **only for byte provenance**. The preexisting independent
spatial completeness gate still requires completed provider coverage,
actual pixel status and verified hashes. A failed provider cannot turn
into a negative catalog check or an operational success. No detector,
threshold, source selection, scientific protocol, or production branch
changes. No probability is enabled.

Permanent fixture consists only of three exact already-public JSON
receipts from the previously authorized successful GitHub Actions
artifact 18131681268 (original ZIP SHA
44c80870a5fd78a5dc51c625227742ae1be07ba5868339d0a071fa4f8ff882e0).
Each extracted file is independently SHA checked in the Kotlin test.
The small ZIP contains no FITS, protected cohort, or credentials.
No new provider request, raw FITS processing, APK, or new experiment.
One prior synthetic complete endpoint regression is also run to ensure
that valid full provider scopes still pass. Scientific calibration
remains unfulfilled.

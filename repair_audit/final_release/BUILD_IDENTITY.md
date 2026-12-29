# Build and export identity

The installed variant carries Android's generated VERSION_NAME, VERSION_CODE
and APPLICATION_ID. Home displays these values, the full Git HEAD, and an
explicit source status, with selectable/wrapping text in RO/EN/IT/DE. Old
hard-coded v7.0 text in the Home toolbar was replaced with version resources.

Gradle observes Git HEAD and tracked changes (including the index) plus
untracked non-ignored app/Gradle input paths. Unrelated generated evidence
directories do not invalidate the source identity. CLEAN means the observed
source checkout meets these checks. It is not a reproducible-binary proof:
local ignored configuration, dependency resolution, toolchain and environment
can still affect output. DIRTY means the HEAD identifies only the base; UNKNOWN
and CI_HEAD_MISMATCH cannot claim an exact revision. GITHUB_SHA is checked
against the observed HEAD, never substituted as a source identity. No release
signing or publication is performed.

Identity must not be hardcoded into its own commit: after committing this
source, build from the exact clean checked-out candidate SHA. Compare generated
BuildConfig fields with git rev-parse HEAD; verify the APK manifest variant and
record its SHA-256 separately. No artifact assembled while the source was dirty
should claim the new exact commit. No secrets or environment variable values
are included in identity.

Scientific exports identify the actual exporter, not historical analysis
software. Added fields to Hunter JSON/CSV (including diagnostic rows), Roman
receipts, archived SPOC evidence, ExoFOP internal report, structured research,
flight JSON/Markdown, vetting CSV/PDF, GWOSC CSV, FITS summary PDF, TFOP/ETD
diagnostics and VOTable/VOEvent extensible metadata. The existing AAVSO SOFTWARE
field is used, not new external-format columns. Newly persisted Hunter receipt
writer identity is separate from analysisRevision; resumed old evidence
cannot thereby be relabelled as having been computed by the current binary.
Legacy receipts retain whatever was saved originally. No observations, FAP,
scientific promotion criteria or user catalogue data changed.

Standalone Kotlin source extraction is not an Android build and uses explicit
UNKNOWN_STANDALONE_REPLAY version/application id and no exact revision. SPOC
workflow and mono replay now include that stub; strict SPOC verifier allows
only the added exporter identity keys while still validating official lexical
decimals and exact source identity. The real Android build uses generated
BuildConfig, not this stub.

Standalone JVM check of AppBuildIdentityTest, RomanEvidenceExportTest and
TessSpocEvidenceExportTest: 7/7 passed, including dirty/mismatch/unknown versus
clean SHA, variant/export consistency and archive-specific invariants.
Full Gradle build/Android runtime/layout tests and final exact commit artifact
are separate acceptance operations.

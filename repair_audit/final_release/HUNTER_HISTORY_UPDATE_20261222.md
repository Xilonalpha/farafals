# Hunter history preservation during version update and backup

## Update contract
Production application ID remains `com.syntesys`; debug has
`.debug` suffix and an independent data sandbox. Debug installation
cannot replace the installed Play app or prove its previous history
survived. In-place update must keep the original application ID and
compatible signing certificate (including a valid rotation proof, if
applicable), and use a newer version code for Play. Do not uninstall or
clear storage. See [Android app updates](https://developer.android.com/google/play/app-updates).

- `AutonomousPlanetHunterSettings` retains private preferences named
  `autonomous_planet_hunter_v1`; migration only updates WorkManager
  reservations/execution metadata and does not clear stored reviews.
- Room's database file name `synthesis_database` is unchanged. The
  12→13 migration adds five nullable TOI metadata columns, leaving old
  measurements untouched. Versions 7→13 are explicitly registered,
  with no destructive migration fallback.
- `noBackupFilesDir/hunter-unpromoted-v1` contains content-addressed
  exploratory receipts. A normal in-place update retains this directory;
  partial download and BLS checkpoint data can be stale or intentionally
  retired by normal scientific execution, not by Room migration.
- Previous hot-cache rows without a verified review archive could be
  lost when replaced by the bounded recent cache. The fix archives
  verified rows before replacement, preserves timing-only records for
  orbital matching only, and keeps malformed legacy containers or
  records byte-for-byte in an isolated quarantine. SHA-addressed
  writes and canonical deduplication are part of the same transaction
  as the new scientific cursor and receipt. No quarantine is promoted,
  used for confirmation or added to normal review exports.
- Repeating a single-dip campaign previously reused one preference key
  regardless of the changed receipt; new keys include the input and
  canonical receipt identities, leaving existing keys untouched.
  Identical records from the same input are idempotent and existing
  export canonical deduplication applies.

## Backup and restore boundary
Both backup XML variants include the shared-preference domain (except
credential, AI-choice and billing settings). Hunter accepted-review
history, its legacy preservation keys and mono screens are therefore
eligible. The rules do not include Room or files; Android always
excludes `noBackupFilesDir` and cache directories, and cloud-backup
quota is 25 MB per app. [Android Auto Backup](https://developer.android.com/identity/data/autobackup).
Neither an in-place update nor an eligible backup policy is a guarantee
of actual backup availability. Export review CSV/JSON before update;
these are scientific exports, not a complete restorable database
backup. Unpromoted diagnostic files, BLS/download checkpoints and Room
are not guaranteed transferable by OS backup. No automatic transfer or
user-data restore was invoked during this audit.

## Evidence and physical handset verification
Targeted standalone JVM test uses actual modified Kotlin history class
against compiled application dependencies, not simulated astronomy:
eight of eight tests passed, including 15 prior timing records, another
global-host record, malformed or wrong-host quarantine, verified
review archive, repeat migration idempotence, hashes, and distinct
single-dip evidence identities. Full Android build/regression results
are separately recorded by the parent release review.

To verify on the production handset, first export and retain the Hunter
review CSV/JSON, note signal/mono counts, historical signal identities,
and current running status; install a verified signed release update
without uninstalling or clearing data, reopen Hunter, export again, and
compare old signal identities and values. New detections may add rows,
but no historical accepted receipt should disappear. Actual
same-certificate production update and OEM cloud/device-transfer
restore were not exercised on a physical handset here.

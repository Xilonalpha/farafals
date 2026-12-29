# Hunter coverage accounting

Pinned source commit: `cca340c0274fc4e2780881d0abb6d7f1c88110fd` plus this coverage patch. No scientific threshold, cadence gate, depth gate, target selection, or notification decision was changed.

The production run uses one chronological 120 s plan for each eligible target. Metadata plan counts count only one native product per ordinary sector, with all discovery sectors preceding all holdout sectors; duplicate and separately numbered campaigns are excluded by the existing policy. A plan with a partial BLS grid is not scored. Completed residual passes on the same plan never make it count twice. A terminal result can contain zero completed grids. Neither a metadata count nor an empty signal repeat test implies a sky-wide exclusion.

## Real reproducible seed coverage

Submit only read-only requests to the official STScI archive:

```sh
repo="$PWD"
d="$(mktemp -d)"
cd "$d"
for n in 97 98; do
  curl -fsSL "https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_${n}_lc.sh" -o "s$n.txt"
done
curl -fsSL https://archive.stsci.edu/hlsps/tess-ebs/hlsp_tess-ebs_tess_lcf-ffi_s0001-s0026_tess_v1.0_cat.csv -o eb.csv
sha256sum s97.txt s98.txt eb.csv
f="$repo/app/src/main/java/com/synthesis/engine/xilon"
kotlinc "$f/PlanetHunterPolicy.kt" "$f/HunterSurveyCoverage.kt" "$repo/repair_audit/hunter_coverage/ReplaySeedRoster.kt" -include-runtime -d replay.jar
java -jar replay.jar
```

Observed results: 13,000 and 12,992 unique accepted TICs in sectors 97 and 98; union 22,970 (independently re-enumerated); intersection 3,022, outside intersection 19,948; 67 withheld by the official EB-policy input and 2,955 eligible under the current selection rule. These are counts from metadata, not FITS downloads or detections.

Observed SHA-256:
- Sector 97: `5302154092858f40f99833f3c2af5d161e956649787fc24db3007b87e1dd7344`
- Sector 98: `cf74aecffe43df81b9c4ac7dab1ec70be65ff24741c8f66910987ef0c427c1b9`
- EB catalog: `97e81f6c01716a431379ab6bd37d1182b611a485107110e0eba830f817ba7a8f`

See `HunterBlsCheckpointTest.interruptionImmediatelyAfterDurableGridCommitRestoresExactFitsCoverage` for the process-style budget interruption control using the unmodified archived sector 3 FITS (SHA-256 `8fc37ca3d0e9f065f74505aaad536554b171627792f22bacb442e515603ed241`). This control does not validate scientific completeness or false-alarm probabilities.

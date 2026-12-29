# Private local bulk HATS access (research only)

The documented one-public-source proof is preserved at 0526afa7. This reader does not repeat it or perform any action automatically. It uses official MAST static HATS source_id index and exact partition listings, not TAP/AIP. Source: https://docs.lsdb.io/en/stable/tutorials/pre_executed/index_table.html and https://docs.aws.amazon.com/AmazonS3/latest/API/API_ListObjectsV2.html.

On private Debian/Ubuntu x86_64 with Python 3.12 and reachable official catalog network, clone exact research commit, verify this manifest from repository root and use the original pinned wheel lock (PyArrow 25.0.1, NumPy 2.3.5, PyYAML 6.0.3). Exact hash-pinned installation:

    python3.12 -m venv .venv
    .venv/bin/python -m pip --isolated install --retries 0 --only-binary=:all: --require-hashes --no-deps -r research/mast-gaia-hats-schema-v1/requirements-lock.txt
    sha256sum -c research/mast-gaia-hats-private-bulk-v1/SHA256SUMS.txt
    .venv/bin/python -B research/mast-gaia-hats-private-bulk-v1/test_bulk.py

Keep private data outside Git checkout: dedicated directory mode 0700, input newline-separated distinct positive signed64 decimal Gaia DR3 IDs mode 0600, max 284; no float conversion. Keep separate private TIC/DR2/DR3 candidate relation. Set PRIVATE_IDS and PRIVATE_DB to local private paths; APPROVED_MAX_BYTES and APPROVED_MAX_REQUESTS are explicit approved cumulative limits, not defaults. Execute only after tests pass:

    umask 077
    .venv/bin/python -B research/mast-gaia-hats-private-bulk-v1/bulk.py --private-id-file "$PRIVATE_IDS" --private-db "$PRIVATE_DB" --max-bytes "$APPROVED_MAX_BYTES" --max-requests "$APPROVED_MAX_REQUESTS"

Private SQLite contains selected source rows and provenance; stdout only aggregate status. Same source/runtime versions, same private input, database and budget required for an explicit restart. Completed units reused; incomplete-run index metadata identity revalidated; complete final journal does not requery. Failed unit preserves failure receipt and completed units with cumulative reservation not refunded; incomplete-unit bytes may need re-reading after explicit resume. No automatic retry or budget extension. Per unit max50 MiB, 90s,256 requests,128 MiB known projected decompressed size. Global persistent budget reserved before every GET, listing reserves maximum page response conservatively. Group all requested IDs by index leaf and main partition; each included rowgroup and column projected once per unit; no global main summary, whole partition download or fallback. A larger leaf/partition can exceed cap and stop, not certify absence. Local journal checksum protects accidental corruption, not malicious writers. Only one process should use a journal.

Prior public example consumed 39.9 MB for one source; not a population-wide estimate. Group reuse may reduce traffic but distant targets could require many GB. Approve bounded cumulative resources before execution. Provider 429, network, schema or budget failure stops. No protected data or credentials required for the official public catalogue.

If no private Linux network, require explicit separate user approval: user-owned private Debian machine/VPS preferred; otherwise new protected GitHub environment, one-shot approval, private roster encoded as base64 secret within GitHub 48KB secret limit (not encryption), dedicated encryption public key for encrypted-only output/checkpoints, private key held outside GitHub. Design and independent inspect the actual workflow before provisioning: no plaintext roster/rows in logs/artifacts/repo, no shell echo, private ephemeral directory and cleanup, no unencrypted checkpoints, no inherited secrets to children. GitHub-hosted runners are not the current private executor and this design does not itself authorize secret setup. No AIP/GAIA secret reuse. No live workflow provided here.

ROW_RETRIEVED and COVARIANCE_VERIFIED_METADATA_ONLY do not certify target association, aperture/PRF contamination, observational independence, null truth or FAP/FPP/NFPP. Missing/duplicate/nonfinite/unsupported evidence remains explicit. Four new hermetic tests passed on local exact source, including actual multi-ID PyArrow projection, no-query completed resume, budget/corruption and invalid source identity. Zero private cohort requests in this implementation test.

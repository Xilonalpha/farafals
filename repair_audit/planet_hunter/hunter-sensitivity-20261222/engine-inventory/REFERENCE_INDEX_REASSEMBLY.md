# Full lexical reference index reconstruction

The original TSV is 1341547 bytes, SHA-256 `21982170e9b220e2b1d3be01c2f832440d4e55e2eff60e3052e78a8e638938fa`, 5374 lines including header.
Its lossless deterministic gzip/base64 encoding is split purely for repository transport.
In this directory run:

```sh
cat REFERENCE_INDEX.tsv.gz.b64.part* | base64 -d | gzip -d > REFERENCE_INDEX.tsv
printf '%s  %s\n' '21982170e9b220e2b1d3be01c2f832440d4e55e2eff60e3052e78a8e638938fa' REFERENCE_INDEX.tsv | sha256sum -c -
```

These references are lexical candidates, not executed call coverage; see REPORT.md for semantic source trace. No source was changed during the frozen inventory.

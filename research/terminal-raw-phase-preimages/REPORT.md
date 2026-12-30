# Recovery of actual visited gate event words

This does not rerun an astronomical search. The earlier real app replay
(f2e297322167b79c278256315239c035c7225bde, Actions 52588503037) verified
407 event digest receipts but did not retain the independently reconstructed
individual preimage words. Reuse its exact original public FITS scalar
reconstruction and pin its code and previously verified result. An AST
instrumentation appends each already serialized 77-byte event record after
the unchanged hash update. It captures no new measurement or clock.
Then decode the binary records independently and check cycle uniqueness,
coverage, hit predicate, finite conditional ratio, original extrema in
binary64, and exact worker SHA. No altered gate, threshold or source data.

All 412 phase entries reproduced the prior verification JSON exactly.
407 measured phases (395 B, 12 A) and five explicitly unavailable zero-
coverage phases. All 9,747 event instances now have retained original raw
word preimages: 9,720 covered event instances and 27 singletons, 594 supported,
9,747 finite conditional ratios. Total 750,519 exact event bytes. They are
instances across overlapping clocks and duplicated photometry, not
independent trials. The 25% phase has five unavailable instances; none
is imputed as an observed zero. The local raw preimage artifact is
content-addressed and not added to the public repository. All input
observations and receipt identities were previously authorized public
regression evidence; no protected identities or outcomes accessed.

The recovery closes the missing *individual numerical words* of these
visited receipts, not the full search family. In particular it cannot
recover unvisited candidates or controls, the joint null distribution,
independence, or a terminal aggregate with calibrated false-alarm rate.
Do not treat the recovered conditional screening ratios as probabilities
or independent Gaussian scores. Existing production remains unchanged.
FAP/FPP/NFPP and equal-false-alarm sensitivity are still unestablished.

Reproduce: `python terminal-raw-phase-preimages/recover.py .` from the
existing pinned evidence directory. RESULT.json binds the replay source
and locally retained gzip/uncompressed content hashes. The independent
decoder checks the raw words after comparing all original receipt SHA
and results; no provider request or new observing campaign is needed.

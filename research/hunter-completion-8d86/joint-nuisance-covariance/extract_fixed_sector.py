"""Exact declaration slices from the previously frozen Kotlin source, no rewriting."""
from pathlib import Path
import hashlib
d=Path(__file__).parent;p=d.parent/"nuisance/TessFitsLightCurveEngine.kt"
s=p.read_text();assert hashlib.sha256(p.read_bytes()).hexdigest()=="53b26fec27528a20370b86dc8141771f5e0aeec217c3792c4473f1f1af9f0f3b"
a=s[s.index("internal fun supportedEpochs("):];a=a[:a.index("\n}\n")+3]
b=s[s.index("data class SectorCheck("):s.index("// Require a single contiguous, bracketed depression")]
out="package com.synthesis.engine.xilon\n\nimport kotlin.math.*\n\n"+a+"\n"+b
assert hashlib.sha256(out.encode()).hexdigest()=="af7e76c5f2c510f7352494f8ad0e161719e8cfcd04b6af684cbaf96c1c1c0d6a"
(d/"ExactFixedSector.kt").write_text(out)
assert hashlib.sha256((d/"TransitShape.kt").read_bytes()).hexdigest()=="3762016fd0f9231e3c21e5a08862f17dd7b8106d23d1a37e344d350a67dcefe1"

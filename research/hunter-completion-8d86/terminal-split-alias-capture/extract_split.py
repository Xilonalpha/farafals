"""Reproduce the exact helper subset used for isolated host testing."""
import sys
from pathlib import Path
src=Path(sys.argv[1]).read_text()
a=src.index('internal interface HunterGateVisitObserver')
b=src.index('    fun requiredEvents');e=src.index('    fun minimumSde')
Path(sys.argv[2]).write_text('package com.synthesis.engine.xilon\nimport kotlin.math.*\n'+src[a:src.index('internal object HunterResiduals')]+'internal object HunterResiduals {\n'+src[src.index('    private const val MIN_RETAINED ='):src.index('    const val MIN_RETAINED_FRACTION')]+src[b:e]+'}\n')

"""Compile unchanged receipt function bodies and exact helpers from either source revision."""
from pathlib import Path
import sys
p=Path(sys.argv[1]);s=p.read_text();code='package com.synthesis.service.worker\nimport org.json.*\nimport java.security.MessageDigest\ninternal object HunterTargetOutcomeReceipt {\n'
code+=s[s.index('    private val identityPattern ='):s.index('    private val gridKeys =')]
code+=s[s.index('    private fun exactInt(value:'):s.index('    private fun strings(a:')]
code+=s[s.index('    private fun orbitalSignature('):s.index('    private fun duplicateMaskSignatures(')]
code+=s[s.index('    private fun hashText(value:'):s.index('    /** Validate the exact admitted A/B identities')]
code+=s[s.index('    private const val PREHISTORY_PROOF_SCHEMA='):s.index('    /** Reconstruct the actually returned selected-rank roster')]
code+='}\n';Path(sys.argv[2]).write_text(code)

"""Synthetic-only hermetic test entry point, no raw trace or row output."""
import os
import sys
import unittest

def deny(event,args):
    if event.startswith("socket.") or event in ("subprocess.Popen","os.system","os.exec","os.posix_spawn","os.spawn","os.fork","os.forkpty"):
        raise RuntimeError("RESEARCH_TEST_NETWORK_OR_CHILD_DENIED")

for key in list(os.environ):
    if "TOKEN" in key.upper() or "SECRET" in key.upper() or "PASSWORD" in key.upper():
        os.environ.pop(key,None)
sys.addaudithook(deny)

class SafeResult(unittest.TestResult):
    def addError(self,test,err):
        self.errors.append((test,"REDACTED"))
        print("SYNTHETIC_FAIL "+test._testMethodName)
    def addFailure(self,test,err):
        self.failures.append((test,"REDACTED"))
        print("SYNTHETIC_FAIL "+test._testMethodName)
    def addSuccess(self,test):
        super().addSuccess(test)
        print("SYNTHETIC_PASS "+test._testMethodName)

import test_cohort_gate
suite=unittest.defaultTestLoader.loadTestsFromTestCase(test_cohort_gate.GateTest)
if suite.countTestCases()!=12:
    raise SystemExit("SYNTHETIC_TEST_COUNT_MISMATCH")
result=SafeResult()
suite.run(result)
if result.testsRun!=12 or not result.wasSuccessful() or result.skipped:
    raise SystemExit("SYNTHETIC_COHORT_SCREEN_FAILED")
print("SYNTHETIC_COHORT_SCREEN_12_OF_12_PASS_NO_REAL_DATA")

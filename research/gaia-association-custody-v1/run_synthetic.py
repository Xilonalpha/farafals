import os
import sys
import unittest
def deny(event,args):
    if event=="subprocess.Popen":
        executable,argv,cwd,env=args
        if executable=="/usr/bin/openssl" and isinstance(argv,list) and argv[0]==executable and argv[1] in ("pkey","pkeyutl","genpkey"):return
        raise RuntimeError("RESEARCH_TEST_CHILD_DENIED")
    if event.startswith("socket.") or event in ("os.system","os.exec","os.posix_spawn","os.spawn","os.fork","os.forkpty"):
        raise RuntimeError("RESEARCH_TEST_NETWORK_OR_CHILD_DENIED")
for key in list(os.environ):
    if "TOKEN" in key.upper() or "SECRET" in key.upper() or "PASSWORD" in key.upper():os.environ.pop(key,None)
sys.addaudithook(deny)
class SafeResult(unittest.TestResult):
    def addError(self,test,err):
        self.errors.append((test,"REDACTED"));print("SYNTHETIC_FAIL "+test._testMethodName)
    def addFailure(self,test,err):
        self.failures.append((test,"REDACTED"));print("SYNTHETIC_FAIL "+test._testMethodName)
    def addSuccess(self,test):
        super().addSuccess(test);print("SYNTHETIC_PASS "+test._testMethodName)
import test_association_recovery
suite=unittest.defaultTestLoader.loadTestsFromTestCase(test_association_recovery.AssociationTest)
if suite.countTestCases()!=5:raise SystemExit("SYNTHETIC_TEST_COUNT_MISMATCH")
result=SafeResult();suite.run(result)
if result.testsRun!=5 or not result.wasSuccessful() or result.skipped:raise SystemExit("SYNTHETIC_ASSOCIATION_RECOVERY_FAILED")
print("SYNTHETIC_ASSOCIATION_RECOVERY_5_OF_5_PASS_NO_REAL_REQUESTS")

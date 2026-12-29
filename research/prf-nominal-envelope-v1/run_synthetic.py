import os,sys,unittest
for k in list(os.environ):
    if any(v in k.upper() for v in ("TOKEN","SECRET","PASSWORD")):os.environ.pop(k,None)
def deny(event,args):
    if event.startswith("socket.") or event in ("subprocess.Popen","os.system","os.exec","os.posix_spawn","os.spawn","os.fork","os.forkpty"):
        raise RuntimeError("RESEARCH_TEST_NETWORK_OR_CHILD_DENIED")
sys.addaudithook(deny)
import test_prf_envelope
class Safe(unittest.TestResult):
    def addError(self,test,err):
        self.errors.append((test,"REDACTED"));print("SYNTHETIC_FAIL "+test._testMethodName)
    def addFailure(self,test,err):
        self.failures.append((test,"REDACTED"));print("SYNTHETIC_FAIL "+test._testMethodName)
    def addSuccess(self,test):
        super().addSuccess(test);print("SYNTHETIC_PASS "+test._testMethodName)
suite=unittest.defaultTestLoader.loadTestsFromTestCase(test_prf_envelope.Proof)
result=Safe();suite.run(result)
if result.testsRun!=5 or not result.wasSuccessful() or result.skipped:raise SystemExit("SYNTHETIC_RESEARCH_PRF_FAILED")
print("SYNTHETIC_RESEARCH_PRF_5_OF_5_PASS_NO_REAL_REQUESTS")

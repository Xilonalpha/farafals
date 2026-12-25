import os,sys,unittest
for key in list(os.environ):
    if key=="GAIA" or any(x in key.upper() for x in ("TOKEN","SECRET","PASSWORD")):os.environ.pop(key,None)
def deny(event,args):
    if event=="subprocess.Popen":
        exe,argv,cwd,env=args
        if exe=="/usr/bin/openssl" and isinstance(argv,(list,tuple)) and len(argv)>1 and argv[0]==exe and argv[1] in ("pkey","genpkey","pkeyutl") and env=={"PATH":"/usr/bin:/bin","LANG":"C","LC_ALL":"C"}:return
        raise RuntimeError("RESEARCH_TEST_CHILD_DENIED")
    if event.startswith("socket.") or event in ("os.system","os.exec","os.posix_spawn","os.spawn","os.fork","os.forkpty"):raise RuntimeError("RESEARCH_TEST_NETWORK_OR_CHILD_DENIED")
sys.addaudithook(deny)
import test_aip_gaia_proof,test_aip_association_custody
class Safe(unittest.TestResult):
    def addError(self,test,err):
        self.errors.append((test,"REDACTED"));print("SYNTHETIC_FAIL "+test._testMethodName)
    def addFailure(self,test,err):
        self.failures.append((test,"REDACTED"));print("SYNTHETIC_FAIL "+test._testMethodName)
    def addSuccess(self,test):
        super().addSuccess(test);print("SYNTHETIC_PASS "+test._testMethodName)
suite=unittest.TestSuite([unittest.defaultTestLoader.loadTestsFromTestCase(test_aip_gaia_proof.AipTest),unittest.defaultTestLoader.loadTestsFromTestCase(test_aip_association_custody.CustodyTest)])
if suite.countTestCases()!=8:raise SystemExit("SYNTHETIC_COUNT_MISMATCH")
result=Safe();suite.run(result)
if result.testsRun!=8 or not result.wasSuccessful() or result.skipped:raise SystemExit("SYNTHETIC_AIP_FAILED")
print("SYNTHETIC_AIP_8_OF_8_PASS_NO_REAL_REQUESTS")

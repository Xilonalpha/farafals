import sys,unittest
import hats_schema, test_hats_schema
def audit(event,args):
    if event.startswith(("socket.","subprocess.","os.system","os.exec","os.spawn")):
        raise RuntimeError("SYNTHETIC_NO_IO")
sys.addaudithook(audit)
r=unittest.TextTestRunner(verbosity=2).run(unittest.defaultTestLoader.loadTestsFromModule(test_hats_schema))
assert r.wasSuccessful() and r.testsRun==8
print("HATS_SCHEMA_SYNTHETIC_8_PASS")

"""Strict zero-network/zero-process wrapper for independent V5 synthetic checks."""
import os
import socket
import sys
import unittest
class ForbiddenOperation(BaseException):pass
attempts=[]
for k in ("GH_TOKEN","GITHUB_TOKEN","ACTIONS_RUNTIME_TOKEN","ACTIONS_ID_TOKEN_REQUEST_TOKEN"):os.environ.pop(k,None)
def deny(event,args):
    if event.startswith("socket.") or event in {"subprocess.Popen","os.system","os.exec","os.posix_spawn","os.fork"}:
        attempts.append(event);raise ForbiddenOperation("V6_MOCK_NETWORK_OR_PROCESS_FORBIDDEN")
sys.addaudithook(deny)
try:socket.getaddrinfo("hermetic-fixture.invalid",None)
except ForbiddenOperation:pass
else:raise SystemExit("V6_DENIAL_SELF_CHECK_FAILED")
if attempts!=["socket.getaddrinfo"]:raise SystemExit("V6_DENIAL_SELF_CHECK_FAILED")
attempts.clear()
suite=unittest.defaultTestLoader.loadTestsFromNames(["test_diagnose_units","test_guard_live"])
result=unittest.TextTestRunner(verbosity=2).run(suite)
if attempts:raise SystemExit("V6_UNEXPECTED_NETWORK_OR_PROCESS")
if not result.wasSuccessful() or result.testsRun!=18:raise SystemExit(2)
print("V6_HERMETIC_18_OF_18_PASS; ZERO_REAL_NETWORK_OR_PROCESS_ATTEMPTS")

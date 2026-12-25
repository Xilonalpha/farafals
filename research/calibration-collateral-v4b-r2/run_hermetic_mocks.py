"""Run all synthetic tests with actual network/process attempts forbidden."""
import os
import socket
import sys
import unittest
from unittest.mock import patch
import contextlib
import io
import runpy
import subprocess
from pathlib import Path

class ForbiddenOperation(BaseException):
    pass

attempts = []
# Keep no Actions token in this test process.
for k in ("GH_TOKEN", "GITHUB_TOKEN", "ACTIONS_RUNTIME_TOKEN", "ACTIONS_ID_TOKEN_REQUEST_TOKEN"):
    os.environ.pop(k, None)

def forbid(event, args):
    if event.startswith("socket.") or event in {
        "subprocess.Popen", "os.system", "os.exec", "os.posix_spawn", "os.fork",
    }:
        attempts.append(event)
        raise ForbiddenOperation("MOCK_SUITE_FORBIDS_REAL_NETWORK_OR_PROCESS")

sys.addaudithook(forbid)
# CPython audit hook fires before socket resolver system call. This is a
# self-check of the denial mechanism, not a network request.
try:
    socket.getaddrinfo("hermetic-fixture.invalid", None)
except ForbiddenOperation:
    pass
else:
    raise SystemExit("HERMETIC_DENIAL_SELF_CHECK_FAILED")
if attempts != ["socket.getaddrinfo"]:
    raise SystemExit("HERMETIC_DENIAL_SELF_CHECK_FAILED")
attempts.clear()
# Original test_no_live_cli_default launches one child. Route only that exact
# invocation through the actual __main__ entry point in this denied interpreter.
# No other subprocess invocation is allowed.
expected_cmd = [sys.executable, str(Path(__file__).parent.resolve() / "stage1_metadata.py")]
cli_calls = []
def in_process_refusal(cmd, *, capture_output, timeout):
    if cmd != expected_cmd or capture_output is not True or timeout != 3 or cli_calls:
        attempts.append("unexpected_subprocess.run")
        raise ForbiddenOperation("MOCK_SUITE_FORBIDS_REAL_NETWORK_OR_PROCESS")
    cli_calls.append(1)
    out, err = io.StringIO(), io.StringIO()
    with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err), patch.object(sys, "argv", [cmd[1]]):
        try:
            runpy.run_path(cmd[1], run_name="__main__")
            rc=0
        except SystemExit as exc:
            if isinstance(exc.code, str):
                print(exc.code, file=sys.stderr)
                rc=1
            else:
                rc=int(exc.code or 0)
    return subprocess.CompletedProcess(cmd, rc, out.getvalue().encode(), err.getvalue().encode())

suite = unittest.defaultTestLoader.loadTestsFromNames(
    ["test_stage1_metadata", "test_guard_live"]
)
with patch.object(subprocess, "run", in_process_refusal):
    result = unittest.TextTestRunner(verbosity=2).run(suite)
if cli_calls != [1]:
    raise SystemExit("HERMETIC_EXPECTED_CLI_REFUSAL_NOT_EXECUTED")
if attempts:
    raise SystemExit("HERMETIC_MOCK_UNEXPECTED_REAL_NETWORK_OR_PROCESS_ATTEMPT")
if not result.wasSuccessful() or result.testsRun != 50:
    raise SystemExit(2)
print("HERMETIC_50_OF_50_PASS; ZERO_REAL_NETWORK_OR_PROCESS_ATTEMPTS_DURING_TESTS")

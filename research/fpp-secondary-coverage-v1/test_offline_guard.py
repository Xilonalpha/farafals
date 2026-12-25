"""Offline audit semantics; no external operation, only synthetic audit events."""
import unittest
import run_pair as rp

class OfflineAudit(unittest.TestCase):
    def setUp(self):
        rp.STAGE="IMPORT_TARGET"
        for key in rp.DENIED: rp.DENIED[key]=0

    def test_denial_is_normal_os_error_without_event_arguments(self):
        with self.assertRaises(PermissionError) as got:
            rp.deny_external("socket.connect", ("SENSITIVE_SENTINEL",))
        self.assertIsInstance(got.exception,OSError)
        self.assertEqual(str(got.exception),"OFFLINE_RUN_NETWORK_OR_CHILD_DENIED")
        self.assertEqual(rp.DENIED["import_socket"],1)

    def test_child_denial_preserved(self):
        for event in ("subprocess.Popen","os.system","os.exec","os.posix_spawn",
                      "os.spawn","os.fork","os.forkpty","os.startfile"):
            with self.assertRaises(PermissionError):
                rp.deny_external(event, ())
        self.assertEqual(rp.DENIED["import_child"],8)
        rp.require_model_offline()

    def test_caught_model_denial_is_still_failure(self):
        rp.STAGE="ORIGINAL_MODEL"
        for event in ("socket.connect","subprocess.Popen"):
            try: rp.deny_external(event, ())
            except OSError: pass
        self.assertEqual(rp.DENIED["other_socket"],1)
        self.assertEqual(rp.DENIED["other_child"],1)
        with self.assertRaisesRegex(ValueError,"^MODEL_EXTERNAL_ATTEMPT_DENIED$"):
            rp.require_model_offline()

    def test_unrelated_local_audit_events_not_denied(self):
        for event in ("open","import","compile","exec"):
            rp.deny_external(event, ())
        self.assertEqual(sum(rp.DENIED.values()),0)

if __name__=="__main__":
    unittest.main()

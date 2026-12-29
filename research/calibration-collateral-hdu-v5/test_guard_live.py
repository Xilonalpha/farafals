import copy
import json
import unittest
from unittest.mock import patch, MagicMock
import urllib.request
import guard_live as g

class GuardTests(unittest.TestCase):
    def setUp(self):
        p="a"*40;h="b"*40
        self.m=g.marker(json.dumps({"synthetic_sha":p,"synthetic_run_id":123,"manifest_sha256":g.MANIFEST_SHA}))
        env={"GITHUB_REF":"refs/heads/"+g.BRANCH,"GITHUB_RUN_ATTEMPT":"1","GITHUB_REPOSITORY":g.REPO,"GITHUB_EVENT_NAME":"push","GITHUB_SHA":h}
        event={"after":h,"before":p,"ref":env["GITHUB_REF"],"forced":False,"commits":[{"id":h}]}
        run={"id":123,"head_sha":p,"head_branch":g.BRANCH,"event":"push","status":"completed","conclusion":"success","run_attempt":1,"repository":{"full_name":g.REPO},"path":g.MOCK_WORKFLOW}
        jobs={"total_count":1,"jobs":[{"name":"mocks","status":"completed","conclusion":"success","steps":[{"name":"Verify frozen source bytes and run mock-only suite","conclusion":"success"}]}]}
        self.args=[self.m,env,event,h,[p],["A\t"+g.MARKER],"",run,jobs]
    def test_valid(self):g.approve(*self.args)
    def test_edits_and_readd(self):
        for delta,history in [(["M\t"+g.MARKER],""),(["A\t"+g.MARKER],"past"),(["A\t"+g.MARKER,"M\tother"],"")]:
            a=copy.deepcopy(self.args);a[5]=delta;a[6]=history
            with self.assertRaises(ValueError):g.approve(*a)
    def test_prior_wrong_or_failed(self):
        for k,v in [("head_sha","c"*40),("conclusion","failure"),("run_attempt",2),("path","wrong"),("event","workflow_dispatch")]:
            a=copy.deepcopy(self.args);a[7][k]=v
            with self.assertRaises(ValueError):g.approve(*a)
    def test_parent_or_push_wrong(self):
        for i,k,v in [(1,"GITHUB_RUN_ATTEMPT","2"),(2,"before","c"*40)]:
            a=copy.deepcopy(self.args);a[i][k]=v
            with self.assertRaises(ValueError):g.approve(*a)
        a=copy.deepcopy(self.args);a[4].append("c"*40)
        with self.assertRaises(ValueError):g.approve(*a)
    def test_skipped_mock_step(self):
        a=copy.deepcopy(self.args);a[8]["jobs"][0]["steps"][0]["conclusion"]="skipped"
        with self.assertRaises(ValueError):g.approve(*a)
    def test_no_redirect_before_token_forward(self):
        import io
        import email.message
        import urllib.response
        class FakeHTTP(urllib.request.HTTPSHandler):
            calls=[]
            def https_open(self,req):
                self.calls.append(req.full_url)
                headers=email.message.Message()
                headers["Location"]="https://untrusted.invalid/"
                response=urllib.response.addinfourl(io.BytesIO(b""),headers,req.full_url,302)
                response.msg="Found"
                return response
        # The subclass replaces the default HTTPS handler, so no network is possible.
        fake=FakeHTTP()
        opener=urllib.request.build_opener(g.NoRedirect(),fake)
        req=urllib.request.Request("https://api.github.com/repos/example",headers={"Authorization":"Bearer synthetic"})
        with self.assertRaisesRegex(ValueError,"LIVE_GUARD_REDIRECT_REJECTED"):
            opener.open(req)
        self.assertEqual(fake.calls,["https://api.github.com/repos/example"])
        # Explicit handler callback must reject before any redirected request exists.
        with self.assertRaisesRegex(ValueError,"LIVE_GUARD_REDIRECT_REJECTED"):
            g.NoRedirect().redirect_request(req,None,302,"Found",{},"https://untrusted.invalid/")
    def test_force_or_multiple_push_rejected(self):
        for k,v in [("forced",True),("commits",[]),("commits",[{"id":"c"*40}]),("commits",[{"id":"b"*40},{"id":"c"*40}])]:
            a=copy.deepcopy(self.args);a[2][k]=v
            with self.assertRaises(ValueError):g.approve(*a)
    def test_exact_workflow_ref(self):
        a=copy.deepcopy(self.args);a[7]["path"]=g.MOCK_WORKFLOW+"@refs/heads/"+g.BRANCH
        g.approve(*a)
        a[7]["path"]=g.MOCK_WORKFLOW+"@refs/heads/main"
        with self.assertRaises(ValueError):g.approve(*a)
    def test_marker_invalid(self):
        for raw in ['{"synthetic_sha":3}', json.dumps(dict(self.m,manifest_sha256="wrong")), json.dumps(dict(self.m,synthetic_run_id=True)),json.dumps(self.m)[:-1]+',"synthetic_sha":"a"}']:
            with self.assertRaises(ValueError):g.marker(raw)

if __name__=="__main__":unittest.main()

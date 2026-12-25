"""One marker-addition-only guard; no observation requests."""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import urllib.request

BRANCH = "research-calibration-prospective"
REPO = "Xilonalpha/farafals"
DIR = "research/calibration-collateral-rows-v7"
MARKER = DIR + "/LIVE-DETECTOR-ROWS-APPROVAL.txt"
MOCK_WORKFLOW = ".github/workflows/research-calibration-collateral-rows-v7-mocks.yml"
MANIFEST_SHA = "fbeedcfe7ba85f3066b2c06f07be85a2cb98e03a657daa7f5a422be9f3ccfa80"
HEX = re.compile(r"[0-9a-f]{40}")

def need(ok):
    if not ok:
        raise ValueError("LIVE_GUARD_REJECTED")

def git(*a):
    return subprocess.check_output(["git", *a], text=True, timeout=15).strip()

def marker(text):
    def pairs(items):
        out = {}
        for k,v in items:
            need(k not in out)
            out[k] = v
        return out
    m = json.loads(text, object_pairs_hook=pairs)
    need(type(m) is dict and set(m) == {"synthetic_sha", "synthetic_run_id", "manifest_sha256"})
    need(type(m["synthetic_sha"]) is str and HEX.fullmatch(m["synthetic_sha"]))
    need(type(m["synthetic_run_id"]) is int and m["synthetic_run_id"] > 0)
    need(m["manifest_sha256"] == MANIFEST_SHA)
    return m

def approve(m, env, event, head, parents, delta, history, run, jobs):
    p = m["synthetic_sha"]
    need(env["GITHUB_REF"] == "refs/heads/" + BRANCH and env["GITHUB_RUN_ATTEMPT"] == "1")
    need(env["GITHUB_REPOSITORY"] == REPO and env["GITHUB_EVENT_NAME"] == "push")
    need(head == event["after"] == env["GITHUB_SHA"] and event["before"] == p and event["ref"] == env["GITHUB_REF"])
    need(event["forced"] is False and type(event["commits"]) is list and len(event["commits"]) == 1 and event["commits"][0]["id"] == head)
    need(parents == [p] and delta == ["A\t" + MARKER] and not history)
    need(run["id"] == m["synthetic_run_id"] and run["head_sha"] == p and run["head_branch"] == BRANCH)
    need(run["event"] == "push" and run["status"] == "completed" and run["conclusion"] == "success" and run["run_attempt"] == 1)
    need(run["repository"]["full_name"] == REPO and run["path"] in (MOCK_WORKFLOW, MOCK_WORKFLOW+"@refs/heads/"+BRANCH))
    need(jobs["total_count"] == 1 and len(jobs["jobs"]) == 1)
    j=jobs["jobs"][0]
    need(j["name"] == "mocks" and j["conclusion"] == "success" and j["status"] == "completed")
    step=[s for s in j["steps"] if s["name"] == "Verify frozen source bytes and run mock-only suite"]
    need(len(step)==1 and step[0]["conclusion"]=="success")

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        raise ValueError("LIVE_GUARD_REDIRECT_REJECTED")

def api(path):
    req=urllib.request.Request("https://api.github.com/repos/"+REPO+path, headers={"Authorization":"Bearer "+os.environ["GH_TOKEN"],"Accept":"application/vnd.github+json","X-GitHub-Api-Version":"2022-11-28"})
    with urllib.request.build_opener(NoRedirect()).open(req,timeout=15) as r:
        need(r.status==200 and r.geturl()==req.full_url)
        b=r.read(1_048_577)
        need(len(b)<=1_048_576)
        return json.loads(b)

def main():
    need(hashlib.sha256(Path(DIR+"/SOURCE-SHA256SUMS.txt").read_bytes()).hexdigest()==MANIFEST_SHA)
    m=marker(Path(MARKER).read_text());p=m["synthetic_sha"]
    event=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
    head=git("rev-parse","HEAD");parents=git("show","-s","--format=%P",head).split()
    delta=git("diff","--name-status","--no-renames",p,head).splitlines()
    history=git("log","--full-history","--format=%H",p,"--",MARKER)
    n=m["synthetic_run_id"];run=api(f"/actions/runs/{n}");jobs=api(f"/actions/runs/{n}/jobs?filter=latest&per_page=100")
    approve(m,os.environ,event,head,parents,delta,history,run,jobs)
    print("LIVE_GUARD_EXACT_PRIOR_GREEN_MOCK_AND_FIRST_MARKER_ADD_PASS")

if __name__=="__main__":
    try: main()
    except Exception: print("LIVE_GUARD_REJECTED");sys.exit(2)

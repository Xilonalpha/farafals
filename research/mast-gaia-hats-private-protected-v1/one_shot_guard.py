"""Exact one-shot marker guard; executed before target-free provider transfer."""
import hashlib,json,os,pathlib,re,subprocess
P="research/mast-gaia-hats-private-protected-v1/LIVE-ONCE.json"
M="research/mast-gaia-hats-private-protected-v1/SHA256SUMS.txt"
W=".github/workflows/research-mast-gaia-hats-private-protected-v1.yml"
def git(*a):
    return subprocess.check_output(["git",*a],text=True).strip()
def need(x):
    if not x:raise ValueError("GUARD")
def main():
    m=json.loads(pathlib.Path(P).read_text())
    need(set(m)=={"synthetic_sha","synthetic_run_id","synthetic_workflow_id","manifest_sha256","byte_limit","request_limit","recipient_cert_sha256"})
    need(type(m["byte_limit"]) is int and 0<m["byte_limit"]<=64*1024**3 and type(m["request_limit"]) is int and 0<m["request_limit"]<=20000)
    need(type(m["recipient_cert_sha256"]) is str and bool(re.fullmatch(r"[a-f0-9]{64}",m["recipient_cert_sha256"])))
    before=m["synthetic_sha"]
    need(type(before) is str and bool(re.fullmatch(r"[a-f0-9]{40}",before)))
    for k in ("synthetic_run_id","synthetic_workflow_id"):
        need(type(m[k]) is int and m[k]>0)
    need(m["manifest_sha256"]==hashlib.sha256(pathlib.Path(M).read_bytes()).hexdigest())
    head=os.environ["GITHUB_SHA"]
    need(os.environ["GITHUB_REPOSITORY"]=="Xilonalpha/farafals" and os.environ["GITHUB_REF"]=="refs/heads/research-calibration-prospective"
         and os.environ["GITHUB_EVENT_NAME"]=="push" and os.environ["GITHUB_RUN_ATTEMPT"]=="1")
    need(head==git("rev-parse","HEAD") and git("show","-s","--format=%P",head)==before)
    event=json.loads(pathlib.Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
    need(event["before"]==before and event["after"]==head and event["ref"]==os.environ["GITHUB_REF"] and event["forced"] is False
         and [x["id"] for x in event["commits"]]==[head])
    need(git("diff","--name-status","--no-renames",before,head)=="A\t"+P)
    # No previous marker on parent; retained marker is not a new authorization.
    need(git("ls-tree",before,"--",P)=="")
    print("LIVE_GUARD_PASS")
if __name__=="__main__":main()

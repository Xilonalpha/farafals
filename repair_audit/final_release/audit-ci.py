#!/usr/bin/env python3
"""Read-only evidence for exact GitHub Actions commits, including complete job matrices."""
import argparse
from collections import Counter
import datetime as dt
import json
import os
import re
import sys
import time
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode, urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener

class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None

def api_get(url):
    endpoint = urlsplit(url)
    if (endpoint.scheme, endpoint.netloc) != ("https", "api.github.com"):
        raise ValueError("Unexpected GitHub REST origin")
    headers = {"Accept": "application/vnd.github+json", "User-Agent": "SINTESYS-CI-audit",
               "X-GitHub-Api-Version": "2022-11-28"}
    if os.getenv("GH_TOKEN"):
        headers["Authorization"] = "Bearer " + os.environ["GH_TOKEN"]
    for attempt in range(3):
        try:
            with build_opener(NoRedirect()).open(Request(url, headers=headers), timeout=30) as resp:
                return json.load(resp), resp.headers.get("Link", "")
        except HTTPError as exc:
            if attempt == 2 or exc.code not in {500, 502, 503, 504}:
                raise
        except (URLError, TimeoutError):
            if attempt == 2:
                raise
        time.sleep(2 ** attempt)

def pages(url, field, get):
    seen_links = set()
    seen_ids = set()
    records = []
    first_path = urlsplit(url).path
    count = None
    while url:
        u = urlsplit(url)
        if (u.scheme, u.netloc, u.path) != ("https", "api.github.com", first_path) or url in seen_links:
            raise ValueError("Invalid next link")
        seen_links.add(url)
        doc, links = get(url)
        if count is None:
            count = doc["total_count"]
        if count != doc["total_count"]:
            raise ValueError("GitHub listing changed during pagination")
        for item in doc[field]:
            if item["id"] in seen_ids:
                raise ValueError("GitHub listing returned duplicate ID")
            seen_ids.add(item["id"])
            records.append(item)
        match = re.search(r'<([^>]+)>;\s*rel="next"', links)
        url = match.group(1) if match else None
    if len(records) != count:
        raise ValueError(f"Incomplete {field}: received {len(records)} of {count}")
    return records

def job_record(row):
    state = row["status"]
    conclusion = row.get("conclusion")
    return {"id": row["id"], "name": row["name"], "status": state,
            "conclusion": conclusion, "url": row.get("html_url"),
            "runner": row.get("runner_name"), "started_at": row.get("started_at"),
            "labels": row.get("labels", []),
            "without_observed_runner": state == "queued" and not row.get("runner_id"),
            "failed_steps": [step["name"] for step in (row.get("steps") or [])
                             if step.get("conclusion") == "failure"]}

def audit(repo, sha, get=api_get):
    if not re.fullmatch(r"[A-Za-z0-9._-]+/[A-Za-z0-9._-]+", repo):
        raise ValueError("Expected owner/repository")
    if not re.fullmatch(r"[a-f0-9]{40}", sha):
        raise ValueError("Expected an exact 40-character commit SHA")
    base = f"https://api.github.com/repos/{repo}/actions/runs"
    results = []
    for run in pages(base + "?" + urlencode({"head_sha": sha, "per_page": 100}),
                     "workflow_runs", get):
        if run["head_sha"] != sha:
            raise ValueError("An Actions run reported a different commit")
        attempt = run["run_attempt"]
        jobs = pages(f"{base}/{run['id']}/attempts/{attempt}/jobs?per_page=100", "jobs", get)
        results.append({"id": run["id"], "name": run["name"], "status": run["status"],
                        "conclusion": run.get("conclusion"), "event": run["event"],
                        "attempt": attempt, "url": run.get("html_url"),
                        "created_at": run.get("created_at"), "jobs": [job_record(j) for j in jobs]})
    statuses = Counter(j["conclusion"] or j["status"] for r in results for j in r["jobs"])
    return {"repo": repo, "sha": sha, "observed_utc": dt.datetime.now(dt.timezone.utc).isoformat(),
            "observed_runs": len(results), "job_counts": dict(statuses), "runs": results,
            "queue_limit": "The public job API does not expose the scheduling reason."}

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("sha", nargs="+")
    parser.add_argument("--repo", default="Xilonalpha/farafals")
    args = parser.parse_args()
    try:
        cases = [audit(args.repo, sha) for sha in args.sha]
    except (ValueError, KeyError, URLError, TimeoutError) as err:
        print(f"CI evidence unavailable: {err}", file=sys.stderr)
        return 2
    print(json.dumps(cases, indent=2))
    return 0

if __name__ == "__main__":
    sys.exit(main())

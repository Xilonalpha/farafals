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
               "X-GitHub-Api-Version": "2026-03-10"}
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

def sintesys_expected_jobs():
    """Reviewed release matrix, intentionally independent from actual CI results."""
    focused = {
        f"focused ({w}, en, {r})"
        for w in (320, 393)
        for r in ("applicationDialogsAndForms", "cameraFramesFromEmulator",
                  "investigationRoutesWithLocalRoomFixture")
    } | {"focused (360, ro, livePhotometryOfficialWasp12, landscape)"}
    visual_configs = (
        "320, 34, 2.0, portrait", "360, 34, 2.0, landscape",
        "412, 36, 1.0, portrait", "393, 36, 2.0, portrait",
        "360, 36, 2.0, landscape", "320, 30, 1.0, portrait",
        "360, 31, 1.0, portrait", "600, 32, 1.0, portrait",
        "393, 33, 1.0, portrait", "360, 35, 1.0, portrait",
        "360, 35, 1.0, landscape", "393, 35, 1.0, portrait",
        "412, 35, 1.0, portrait", "480, 35, 1.0, portrait",
        "600, 35, 1.0, portrait", "320, 35, 1.5, portrait",
        "320, 35, 1.3, portrait", "320, 35, 2.0, portrait",
        "393, 35, 2.0, portrait", "360, 35, 1.3, landscape",
        "360, 35, 1.5, landscape", "360, 35, 2.0, landscape",
    )
    visual = {f"visual ({cfg})" for cfg in visual_configs} | {
        f"visual ({width}, 35, 2.0, {layout}, {locale})"
        for width, layout in ((320, "portrait"), (360, "landscape"))
        for locale in ("ro", "it", "de")
    }
    api_matrix = range(30, 37)
    return {
        "android.yml": {"build"},
        "wasp126.yml": {"spoc"},
        "international-catalog-probe.yml": {"probe"},
        "gaia-live-audit.yml": {"gaia"},
        "research-planet-hunter.yml": {"audit"},
        "research-spoc-dvr-bootstrap.yml": {"audit"},
        "rc123-roman.yml": {"roman_jvm"},
        "rc123-hunter-device.yml": {f"verify ({api})" for api in (30, 35, 36)},
        "rc123-device.yml": {f"emulator ({api})" for api in api_matrix},
        "rc123-hunter-residual.yml": {f"android ({api})" for api in api_matrix} |
                                   {"jvm", "Unsigned Play bundle preflight (no upload)"},
        "rc123-visual-audit.yml": visual | focused,
    }


def sintesys_ci_gate(snapshot):
    """Workflow coverage and status only; never authorizes signing or release."""
    expected = sintesys_expected_jobs()
    candidates = {}
    for run in snapshot["runs"]:
        path = (run.get("path") or "").split("@", 1)[0].removeprefix(".github/workflows/")
        if path not in expected or run.get("head_branch") != "integration-rc123":
            continue
        if run.get("event") not in {"push", "workflow_dispatch"}:
            continue
        if path not in candidates or (run["id"], run["attempt"]) > (
            candidates[path]["id"], candidates[path]["attempt"]
        ):
            candidates[path] = run
    checks = {}
    for path, want in expected.items():
        run = candidates.get(path)
        jobs = [] if run is None else run["jobs"]
        frequencies = Counter(j["name"] for j in jobs)
        missing = sorted(want - frequencies.keys())
        extra = sorted(frequencies.keys() - want)
        duplicates = sorted(name for name, count in frequencies.items() if count > 1)
        not_successful = sorted(j["name"] for j in jobs if
                                j["status"] != "completed" or j.get("conclusion") != "success")
        passed = bool(run and run["status"] == "completed" and run["conclusion"] == "success" and
                      not (missing or extra or duplicates or not_successful))
        checks[path] = {"run_id": run["id"] if run else None, "passed": passed,
                        "missing_jobs": missing, "unexpected_jobs": extra,
                        "duplicate_jobs": duplicates, "jobs_not_succeeded": not_successful}
    return {"scope": "exact CI matrix only; not signed release approval",
            "expected_workflows": len(expected), "expected_jobs": sum(map(len, expected.values())),
            "passed": all(check["passed"] for check in checks.values()), "checks": checks}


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
        if any((j.get("run_id"), j.get("run_attempt"), j.get("head_sha")) != (run["id"], attempt, sha)
               for j in jobs):
            raise ValueError(f"Jobs for run {run['id']} do not all match the exact commit and attempt")
        results.append({"id": run["id"], "name": run["name"], "status": run["status"],
                        "conclusion": run.get("conclusion"), "event": run["event"],
                        "path": run.get("path"), "head_branch": run.get("head_branch"),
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
    parser.add_argument("--require-sintesys-matrix", action="store_true",
                        help="fail unless every exact integration-rc123 matrix job succeeded")
    args = parser.parse_args()
    try:
        cases = [audit(args.repo, sha) for sha in args.sha]
        if args.require_sintesys_matrix:
            for case in cases:
                case["sintesys_ci_gate"] = sintesys_ci_gate(case)
    except (ValueError, KeyError, URLError, TimeoutError) as err:
        print(f"CI evidence unavailable: {err}", file=sys.stderr)
        return 2
    print(json.dumps(cases, indent=2))
    if args.require_sintesys_matrix and not all(c["sintesys_ci_gate"]["passed"] for c in cases):
        return 1
    return 0

if __name__ == "__main__":
    sys.exit(main())

#!/usr/bin/env python3
"""Build a semantic inventory alongside (not instead of) the lexical audit."""
import argparse
from collections import Counter
import csv
from importlib.util import module_from_spec, spec_from_file_location
import json
from pathlib import Path
import re
import subprocess

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
APP = ROOT / "app/src/main/java/com/synthesis"
spec = spec_from_file_location("layout_mask", HERE / "check-layout.py")
layout = module_from_spec(spec)
spec.loader.exec_module(layout)
BASE = "source-only"
KOTLIN = {p.name: p for p in APP.rglob("*.kt")}
ROWS = {}
ALIASES = {}
SUBROUTES = {"evidence_graph", "anomalies", "hypotheses", "discoveries"}
MODAL = re.compile(r"\b(AlertDialog|Dialog|ModalBottomSheet|DropdownMenu)\s*\(")
FUNCTION = re.compile(r"\bfun\s+(?:<[^>{}\n]+>\s*)?([A-Za-z_]\w*)\s*\(")


def load(name):
    file = KOTLIN[name + ".kt"]
    return file.relative_to(ROOT).as_posix(), file.read_text(encoding="utf-8")


def matches(name, expression):
    path, source = load(name)
    return [(m, f"{path}:{source.count(chr(10), 0, m.start()) + 1}") for m in re.finditer(expression, source, re.M)]


def add(identity, parent, kind, source, note="", evidence=BASE):
    assert identity not in ROWS, identity
    ROWS[identity] = (identity, parent, kind, source, evidence, note)


def alias(key, identity, note, source):
    assert key not in ALIASES and key not in ROWS, key
    ALIASES[key] = (key, identity, source, note)


def routes():
    for m, source in matches("SynthesisNavHost", r'\bcomposable\s*\(\s*"([^"]+)"'):
        route = m[1]
        stem = re.split(r"[/\?]", route, maxsplit=1)[0]
        if "?" in route:
            alias("entry/" + route, stem, "Parameter changes initial module or target, not the renderer", source)
            add(stem + "/parameterized_entry", stem, "state", source, route)
        else:
            parent = "investigation" if stem in SUBROUTES else ""
            note = f"Route: {route}"
            add(stem, parent, "subscreen" if parent else "screen", source, note)


def advanced():
    enum = dict((m[1], (m[2], source)) for m, source in matches(
        "AdvancedTab", r'^\s*([A-Z][A-Z_]+)\("([^"]+)"[^\n]*[;,]\s*$'))
    redirects = {m[1]: (m[2], source) for m, source in matches(
        "AdvancedTab", r'^\s*([A-Z][A-Z_]+)\s*->\s*([A-Z][A-Z_]+)\s*$')}
    hidden = {m[1] for m, _ in matches("AdvancedTab", r'^\s*([A-Z][A-Z_]+)\([^\n]*catalogGroup\s*=\s*null')}
    assert hidden == redirects.keys()
    assert hidden <= enum.keys()
    for symbol, (label, source) in enum.items():
        key = "advanced_lab/" + symbol.lower()
        if symbol in hidden:
            dest, loc = redirects[symbol]
            assert dest in enum and dest not in hidden, dest
            alias(key, "advanced_lab/" + dest.lower(), "canonicalModule() alias", loc)
        else:
            add(key, "advanced_lab", "tab", source,
                label + ("; opens dedicated camera view" if symbol == "AR_SKY_CAMERA" else "") +
                "; tab strip and catalog entry share one module identity")


def indexed(name, parent, expr, labels, kind="tab"):
    indices = set()
    for m, source in matches(name, expr):
        i = int(m[1])
        if i not in indices:
            add(parent + "/" + labels[i], parent, kind, source, f"Selector value {i}")
        indices.add(i)
    assert indices == set(labels), (name, indices, labels)


def tabs():
    path, deep = load("DeepHuntViewModel")
    enum = re.search(r"enum class DeepHuntTab[^{}]*\{([^}]*)\}", deep)
    assert enum is not None
    for m in re.finditer(r'^\s*([A-Z][A-Z_]+)\("([^"]+)"\)', enum[1], re.M):
        line = deep.count("\n", 0, enum.start(1) + m.start(1)) + 1
        add("deep_hunt/" + m[1].lower(), "deep_hunt", "tab", f"{path}:{line}", m[2])
    for m, source in matches("TerraFrontierScreen", r'\.testTag\("terra_tab_([^"]+)"\)'):
        add("terra_frontier/" + m[1], "terra_frontier", "tab", source)
    indexed("XilonDiscoveryScreen", "xilon_discovery", r'role\s*=\s*Role.Tab,\s*onClick\s*=\s*\{ targetListTab = (\d+)',
            {0: "tic_toi_catalog", 1: "nasa_curated", 2: "transit_planner"})
    indexed("JwstTransmissionSpectroscopyView", "advanced_lab/jwst_spectroscopy",
            r'role\s*=\s*Role.Tab,\s*onClick\s*=\s*\{ activeSubTab = (\d+)',
            {0: "archival_anomaly_comparator", 1: "atmospheric_models"}, "subtab")
    for m, source in matches("MastBatchProcessingView", r'onClick\s*=\s*\{ selectedFilterTab = "([A-Z]+)"'):
        add("advanced_lab/mast_batch/" + m[1].lower(), "advanced_lab/mast_batch", "subtab", source)
    owner = "xilon_discovery/ai_fullscreen"
    source = matches("XilonDiscoveryScreen", r"\bAiFullscreenChatDialog\(")[0][1]
    add(owner, "xilon_discovery", "overlay", source, "Requires active result")
    indexed("XilonDiscoveryComponents", owner, r'\.clickable\s*\{ activeTab = (\d+)',
            {0: "chat", 1: "evaluation"}, "subtab")
    for tic in ("167418703", "141913165"):
        nested = "tic_" + tic
        for m, source in matches("Tic" + tic + "RechartsHtmlBuilder", r'<button [^>]+data-tab="([a-z]+)"'):
            add(nested + "/" + m[1], nested, "subtab", source, "WebView button, not a Compose tab")
    for m, source in matches("Tic141913165RechartsView", r"^\s*Tic1419AnalysisTab\.([A-Z_]+)\s*->"):
        equivalent = {"TRANSIT_DEPTH": "transit", "PROFILE_SYMMETRY": "symmetry", "JSON_PARAMETERS": "json"}[m[1]]
        # Do not mark fallback as visually equivalent: alternate renderer requires independent evidence.
        add("tic_141913165/" + equivalent + "/native_fallback", "tic_141913165/" + equivalent,
            "state", source, "Native presentation of the same subject; distinct visual evidence needed")
    for m, source in matches("TerraFrontierScreen", r'item\(key = "(official_[^"]+)"'):
        add("terra_frontier/" + m[1], "terra_frontier", "panel", source, "Persistent content outside tab selector")
    for m, source in matches("XilonDiscoveryScreen",
                             r'item\(key = "(official_spoc_dv|autonomous_planet_hunter)"'):
        add("xilon_discovery/" + m[1], "xilon_discovery", "panel", source, "Persistent content outside tab selector")
    external = {
        "LockScreenPaywall": ("deep_hunt", "advanced_lab"),
    }
    for renderer, owners in external.items():
        for parent in owners:
            source = matches("SynthesisNavHost", r"\b" + renderer + r"\(")[0][1]
            add(parent + "/paywall", parent, "state", source, "Shared renderer; distinct entry/return context")


def state_branches():
    providers = {
        "ExoplanetScreen": ("exoplanets", "ExoplanetUiState"),
        "XilonDiscoveryScreen": ("xilon_discovery", "XilonUiState"),
        "InvestigationDetailScreen": ("investigation", "AnalysisState"),
        "RomanMicrolensingView": ("advanced_lab/roman_microlensing", "MicrolensingArchiveState"),
    }
    for name, (parent, state) in providers.items():
        path, src = load(name)
        masked = layout.mask(src)
        branches = {}
        for m in re.finditer(r"\b" + state + r"\.([A-Z]\w*)\s*->", masked):
            # Conditions shared across non-rendering data extraction and rendering are one state.
            branches[m[1]] = f"{path}:{src.count(chr(10), 0, m.start()) + 1}"
        assert branches, name
        for branch, loc in branches.items():
            add(parent + "/state/" + branch.lower(), parent, "state", loc, "Conditional UI branch")
    probes = {
        "xilon_discovery": ("XilonDiscoveryScreen", {
            "tic_loading": "if (ticPage.loading)",
            "tic_failure": "if (ticPage.failed)",
            "tic_empty": "if (filteredTicCandidates.isEmpty())",
            "tic_paging": "tic_navigation",
        }),
        "exoplanet_dashboard": ("ExoplanetDashboardScreen", {
            "empty_catalog": "chart.rows == 0L",
            "loading": "!generationChecked",
            "error": "Combined chart could not be prepared.",
            "success": "dashboard_mixed_density",
            "nasa_unavailable": "NASA dashboard snapshot is unavailable.",
            "nasa_scope": "dashboard_nasa_disk_scope",
            "detail_error": "html?.isFailure == true",
            "renderer_retry": "else if (rendererUnavailable)",
            "detail_paging": "dashboard_mixed_next",
            "populated_graph": "webView.loadDataWithBaseURL",
        }),
        "advanced_lab/fits_summary": ("FitsHeaderSummaryScreen", {
            "import_error": "if (loadErrorMessage != null)",
            "validated_header": "if (hasValidHeader)",
            "empty_header": "if (!hasValidHeader)",
        }),
        "new_investigation": ("NewInvestigationScreen", {"ime_shown": "OutlinedTextField"}),
        "investigation": ("InvestigationDetailScreen", {"unseeded_or_unavailable": "investigation?.title"}),
        "advanced_lab/ar_sky_camera": ("ArSkyCameraScreen", {
            "permission_rationale": "showPermissionDialog && !hasCameraPermission",
            "permission_system_prompt": "launch(",
            "permission_granted_preview": "useLiveCameraFeed && hasCameraPermission && lifecycleStarted",
            "sky_only": "!useLiveCameraFeed || !hasCameraPermission",
            "camera_unavailable": "onCameraUnavailable",
        }),
    }
    for parent, (name, states) in probes.items():
        for key, token in states.items():
            anchors = matches(name, re.escape(token))
            assert anchors, (parent, name, key, token)
            loc = anchors[0][1]
            add(parent + "/state/" + key, parent, "state", loc, "Requires runtime proof; OS overlays are not app views")


def source_overlays():
    # Key on Kotlin owner and display condition instead of the source line number.
    # An unreviewed conditional/overload remains an explicit source candidate.
    for file in sorted((APP / "ui").rglob("*.kt")):
        path = file.relative_to(ROOT).as_posix()
        src = file.read_text(encoding="utf-8")
        masked = layout.mask(src)
        funcs = list(FUNCTION.finditer(masked))
        counts = Counter()
        for m in MODAL.finditer(masked):
            owner = next((f[1] for f in reversed(funcs) if f.start() < m.start()), file.stem)
            if owner == "AiFullscreenChatDialog" or (file.stem == "ArSkyCameraScreen" and m[1] == "Dialog"):
                continue  # explicit semantic entry above
            identity = f"overlay/{file.stem}/{owner}/{m[1]}"
            counts[identity] += 1
            identity += f"/{counts[identity]}"
            add(identity, "", "overlay", f"{path}:{src.count(chr(10), 0, m.start()) + 1}",
                "Source modal; invoking route, data and focus states require runtime mapping")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, required=True)
    opt = parser.parse_args()
    routes()
    advanced()
    tabs()
    state_branches()
    source_overlays()
    assert all(not row[1] or row[1] in ROWS for row in ROWS.values())
    assert all(row[1] in ROWS for row in ALIASES.values())
    assert not ROWS.keys() & ALIASES.keys()
    opt.out.mkdir(exist_ok=True, parents=True)
    for name, fields, rows in (
        ("ui-surfaces.tsv", ("id", "parent", "kind", "source", "verification", "notes"), ROWS),
        ("ui-surface-aliases.tsv", ("alias", "canonical_id", "source", "notes"), ALIASES),
    ):
        with (opt.out / name).open("w", encoding="utf-8", newline="") as stream:
            writer = csv.writer(stream, delimiter="\t", lineterminator="\n")
            writer.writerow(fields)
            writer.writerows(rows[key] for key in sorted(rows))
    sha = subprocess.check_output(["git", "-C", str(ROOT), "rev-parse", "HEAD"], text=True).strip()
    result = {
        "checkout_commit": sha,
        "navigation_patterns": len(matches("SynthesisNavHost", r'\bcomposable\s*\(\s*"([^"]+)"')),
        "canonical": len(ROWS), "aliases": len(ALIASES),
        "by_kind": dict(sorted(Counter(row[2] for row in ROWS.values()).items())),
        "verified_runtime": 0,
    }
    dest = opt.out / "ui-surfaces-summary.json"
    dest.write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
    print(dest.read_text(encoding="utf-8"), end="")


if __name__ == "__main__":
    main()

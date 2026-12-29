#!/usr/bin/env python3
"""Source-driven UI checklist; static sightings never certify rendering."""
import argparse
from bisect import bisect_right
from collections import Counter
import csv
import hashlib
from importlib.util import module_from_spec, spec_from_file_location
from itertools import product
import json
from pathlib import Path
import re
import subprocess

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
spec = spec_from_file_location("layout_mask", HERE / "check-layout.py")
layout = module_from_spec(spec)
spec.loader.exec_module(layout)
LOCALES = ("ro", "en", "it", "de")
ORIENTATIONS = ("portrait", "landscape")
SCALES = (100, 130, 150, 200)
CONFIGS = tuple(product(LOCALES, ORIENTATIONS, SCALES))
DECL = re.compile(r'\b(?:fun|class|object|interface)\s+(?:<[^>{}\n]+>\s*)?([A-Za-z_]\w*)')
ANNOTATED = re.compile(r'@\s*(?:androidx\.compose\.runtime\.)?Composable\b(?:\s|@[\w.]+(?:\([^{}\n]*\))?|\b(?:internal|private|public|protected|inline|operator|tailrec|infix|override|actual|expect)\b)*\s*fun\s+(?:<[^>{}\n]+>\s*)?([A-Za-z_]\w*(?:\.[A-Za-z_]\w*)*)')
CALL = re.compile(r'\b([A-Za-z_]\w*)\s*(?=\(|\{)')
XML = re.compile(r'<(button|select|option|input|label|canvas|svg|dialog|form|details|summary)\b[^>]*', re.I)
LAYOUT = {"Box","BoxWithConstraints","Row","FlowRow","Column","FlowColumn","LazyRow","LazyColumn","LazyVerticalGrid","LazyHorizontalGrid","Layout","Scaffold","HorizontalPager","VerticalPager","NavigationRail","NavigationBar","AnimatedVisibility","AnimatedContent"}
CONTROLS = {"Button","TextButton","IconButton","IconToggleButton","OutlinedButton","FilledTonalButton","ElevatedButton","FloatingActionButton","ExtendedFloatingActionButton","Checkbox","Switch","Slider","RangeSlider","RadioButton","FilterChip","InputChip","AssistChip","SuggestionChip","Icon","Text","BasicText","TextField","OutlinedTextField","BasicTextField","DropdownMenu","DropdownMenuItem","ExposedDropdownMenuBox","DatePicker","TimePicker","SearchBar","LinearProgressIndicator","CircularProgressIndicator","Snackbar","SnackbarHost","NavigationBarItem","BackHandler"}
BRANCH = {"NavHost","composable","dialog","navigation","item","items","itemsIndexed","stickyHeader","testTag","clickable","combinedClickable","selectable","toggleable","pointerInput","semantics","clearAndSetSemantics","contentDescription","mergeDescendants"}
SELECTOR = re.compile(r'\b([a-z]\w*(?:Tab|Pane|Page|Section))\s*==\s*(\d+|[A-Z]\w*\.[A-Z][A-Z_0-9]*)\b')
SELECTOR_WHEN = re.compile(r'\bwhen\s*\(\s*([a-z]\w*(?:Tab|Pane|Page|Section))\s*\)\s*\{')
CASE = re.compile(r'(?m)^[ \t]*([A-Z]\w*\.[A-Z][A-Z_0-9]*|\d+)[ \t]*(?=->|,)') 
TAG_LITERAL = re.compile(r'\btestTag\(\s*"([^"\\$\r\n]+)"')

def tab_states(masked):
    for m in SELECTOR.finditer(masked):
        yield m.start(2), f"{m[1]}={m[2]}"
    for scope in SELECTOR_WHEN.finditer(masked):
        start=scope.end()
        braces=re.finditer(r'[{}]', masked[start:])
        depth=1
        boundary=None
        for brace in braces:
            depth += 1 if brace.group()=="{" else -1
            if depth==0:
                boundary=start+brace.start()
                break
        if boundary is None:
            continue
        body=masked[start:boundary]
        last=0
        depth=0
        for case in CASE.finditer(body):
            consumed=body[last:case.start()]
            depth+=consumed.count("{")-consumed.count("}")
            last=case.start()
            if depth==0:
                yield start+case.start(1), f"{scope[1]}={case[1]}"


def classify(name, local):
    if name in local: return "compose-call"
    if name in LAYOUT: return "container"
    if name in CONTROLS: return "control"
    if name in BRANCH: return "route-dynamic-slot-or-interaction"
    if name in {"AndroidView","WebView","Canvas","drawWithCache","drawBehind","drawIntoCanvas"}: return "renderer"
    if re.fullmatch(r'[A-Z]\w*(?:Screen|Tab|TabRow|Card|Dialog|Menu|Sheet|Panel|Chart|Graph|Form|Picker|Selector|Banner|Table|Section|Drawer|Results|Summary|View|Bar)', name) or name in {"Tab","TabRow","ScrollableTabRow","PrimaryTabRow","SecondaryTabRow","Surface","Card","AlertDialog","Dialog","ModalBottomSheet","TopAppBar","BottomAppBar"}:
        return "surface-candidate"
    return None

def present(sources):
    local = {m.group(1).split(".")[-1] for _, _, masked in sources for m in ANNOTATED.finditer(masked)}
    for path, src, masked in sources:
        decl = list(DECL.finditer(masked))
        offsets = [m.start() for m in decl]
        lines = [m.start() for m in re.finditer("\n", src)]
        emitted = set()
        source_lines = src.splitlines()
        def row(at, group, name):
            ln = bisect_right(lines, at)
            col = at - (lines[ln-1] if ln else -1)
            near = bisect_right(offsets, at) - 1
            owner = decl[near].group(1) if near >= 0 else ""
            key = (at,group,name)
            if key in emitted:
                return None
            emitted.add(key)
            cid = hashlib.sha256(f"{path}:{ln+1}:{col}:{group}:{name}".encode()).hexdigest()[:20]
            hint = source_lines[ln].strip() if ln < len(source_lines) else ""
            return (cid,path,ln+1,col,owner,group,name,hint)
        declarations = {m.start(1): m.group(1) for m in ANNOTATED.finditer(masked)}
        for at, name in declarations.items():
            yield row(at, "compose-definition", name)
        for m in CALL.finditer(masked):
            if m.start() in declarations or re.search(r'\bfun\s+(?:<[^>]+>\s*)?$',masked[max(0,m.start()-120):m.start()]):
                continue
            category = classify(m.group(1),local)
            if category: yield row(m.start(), category, m.group(1))
        for at, identity in tab_states(masked):
            yield row(at, "tab-or-pane-source-state", identity)
        for tag in TAG_LITERAL.finditer(src):
            if masked[tag.start():].startswith("testTag("):
                yield row(tag.start(), "navigation-anchor", tag.group(1))
        for m in layout.CALL.finditer(masked):
            keyword = re.sub(r'\s+','',m.group(1))
            if keyword in {"maxLines","TextOverflow.Ellipsis"} and not src[src.rfind("\n",0,m.start())+1:m.start()].lstrip().startswith("import "):
                yield row(m.start(),"text-truncation",keyword)
        # HTML/template surfaces, including JS-generated SVG. Static tags may repeat at runtime.
        if "/ui/" in path or path.endswith((".html",".js",".xml")):
            for m in XML.finditer(src):
                if not masked[m.start():m.end()].strip() or path.endswith((".html",".js",".xml")):
                    yield row(m.start(),"markup-control",m.group(1).lower())
            for m in re.finditer(r'\b(?:data-idx|role|aria-label|contentDescription|singleLine)\s*=',src):
                yield row(m.start(),"accessibility-or-dynamic-selector",m.group(0).strip("="))

def gather(root):
    for f in sorted((root/"app/src/main").rglob("*")):
        if not f.is_file() or f.suffix not in {".kt",".html",".js",".xml"}: continue
        path = f.relative_to(root).as_posix()
        if layout.SKIP_DIRS.intersection(f.relative_to(root).parts): continue
        if f.suffix == ".xml" and "/res/layout" not in path: continue
        src=f.read_text(encoding="utf-8")
        masked=layout.mask(src) if f.suffix==".kt" else src
        if f.suffix==".kt" and "/ui/" not in path and not layout.UI.search(masked): continue
        yield path,src,masked

def receipts(src, sha, ids):
    found={}
    if src is None: return found
    with src.open(encoding="utf-8",newline="") as stream:
        for record in csv.DictReader(stream,delimiter="\t"):
            key=(record["component_id"],record["locale"],record["orientation"],int(record["font_percent"]))
            status=record.get("verdict")
            evidence=record.get("evidence","").strip()
            if key in found or key[0] not in ids or key[1:] not in CONFIGS or record.get("commit") != sha or status not in {"PASSED","FAILED","BLOCKED","NOT_APPLICABLE"} or not evidence:
                raise ValueError(f"invalid or ambiguous receipt: {key}")
            found[key]=(status,evidence)
    return found

def self_test():
    src='// Card {}...\n@Composable\nfun Demo() { \n TabRow{}; AlertDialog(onDismissRequest={}); Demo(); Text("Button {}")\n}'
    rows=[r for r in present([("app/src/main/java/ui/Demo.kt",src,layout.mask(src))]) if r]
    assert ("compose-definition","Demo") in [r[5:7] for r in rows]
    assert ("compose-call","Demo") in [r[5:7] for r in rows]
    assert not any(r[6] in {"Button","Card"} for r in rows),rows
    assert len(CONFIGS)==32 and len({r[0] for r in rows})==len(rows)
    states = """
        if (targetListTab == 2) { Text("planner") }
        when (selectedTab) {
            DeepHuntTab.ONE,
            DeepHuntTab.TWO -> Pane {
                when (foo) {
                    State.OTHER -> Label()
                }
            }
            DeepHuntTab.THREE -> Pane()
        }"""
    assert {name for _,name in tab_states(layout.mask(states))} == {
        "targetListTab=2", "selectedTab=DeepHuntTab.ONE",
        "selectedTab=DeepHuntTab.TWO", "selectedTab=DeepHuntTab.THREE"
    }


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out",type=Path,required=True)
    parser.add_argument("--receipts",type=Path)
    opt=parser.parse_args()
    self_test()
    sha=subprocess.check_output(["git","-C",str(ROOT),"rev-parse","HEAD"],text=True).strip()
    sources=list(gather(ROOT))
    rows=[r for r in present(sources) if r]
    ids={r[0] for r in rows}
    assert rows and len(ids)==len(rows)
    facts=receipts(opt.receipts,sha,ids)
    opt.out.mkdir(parents=True,exist_ok=True)
    with (opt.out/"ui-component-inventory.tsv").open("w",encoding="utf-8",newline="") as f:
        writer=csv.writer(f,delimiter="\t")
        writer.writerow(("component_id","source","line","column","nearest_declaration","kind","symbol","source_hint"))
        writer.writerows(rows)
    totals=Counter()
    with (opt.out/"ui-component-matrix.tsv").open("w",encoding="utf-8",newline="") as f:
        writer=csv.writer(f,delimiter="\t")
        writer.writerow(("commit","component_id","locale","orientation","font_percent","verdict","evidence"))
        for cid,*_ in rows:
            for config in CONFIGS:
                status,proof=facts.get((cid,*config),("NOT_RUN",""))
                totals[status]+=1
                writer.writerow((sha,cid,*config,status,proof))
    result={"commit":sha,"sources":len(sources),"source_candidates":len(rows),"configurations":len(CONFIGS),
            "verdicts":dict(totals),"kinds":dict(Counter(r[5] for r in rows)),
            "limits":"Lexical source checklist. Runtime-generated rows, computed destinations and states, aliases and foreign renderers need explicit expansion. Existing route screenshots do not certify every nested component."}
    (opt.out/"ui-component-matrix-summary.json").write_text(json.dumps(result,indent=2)+"\n",encoding="utf-8")
    print(json.dumps(result))

if __name__=="__main__":
    main()

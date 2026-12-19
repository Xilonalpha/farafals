#!/usr/bin/env python3
"""Lexical inventory of Kotlin UI constraints. Review flags are not runtime verdicts."""
import argparse
import collections
import csv
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CALL = re.compile(r'\b(maxLines|TextOverflow\s*\.\s*Ellipsis|height|heightIn|requiredHeight|width|widthIn|requiredWidth|size|requiredSize|Row|FlowRow|LazyRow|Canvas|drawWithCache|drawBehind|AlertDialog|Dialog|fontSize|LazyColumn|LazyVerticalGrid|verticalScroll|horizontalScroll|Modifier\s*\.\s*clipToBounds|imePadding|windowInsetsPadding)\b')
UI = re.compile(r'@\s*Composable\b|\b(?:setContent|AndroidView|Canvas|AlertDialog|Dialog|Layou[t])\s*\(')
SKIP_DIRS = {"build", "generated", "androidTest", "test"}

def mask(text):
    """Mask comments and literals without moving offsets/newlines."""
    out=list(text); i=0
    while i<len(text):
        start=i
        if text.startswith("//",i):
            i=text.find("\n",i)
            if i<0:i=len(text)
        elif text.startswith("/*",i):
            i+=2; depth=1
            while i<len(text) and depth:
                if text.startswith("/*",i):depth+=1;i+=2
                elif text.startswith("*/",i):depth-=1;i+=2
                else:i+=1
        elif text.startswith('"""',i):
            close=text.find('"""',i+3)
            i=len(text) if close<0 else close+3
        elif text[i] in "\"'":
            delim=text[i]; i+=1
            while i<len(text):
                if text[i]=='\\':i=min(len(text),i+2)
                elif text[i]==delim:i+=1;break
                else:i+=1
        else:
            i+=1;continue
        for j in range(start,i):
            if out[j] not in "\r\n":out[j]=" "
    return "".join(out)

def classification(kind,line,near,owner):
    if kind in {"maxLines","TextOverflow.Ellipsis"}:
        if re.search(r"\bonValueChange\b|OutlinedTextField|BasicTextField|TextField\(",near):
            return "text-input-line-limit-check"
        return "verify-complete-text-or-accessible-detail"
    if kind in {"AlertDialog","Dialog"}:
        return "dialog-scroll-observed-nearby" if re.search(r"\b(?:verticalScroll|LazyColumn)\b",near) else "dialog-body-scroll-auto-or-review"
    if kind in {"Canvas","drawWithCache","drawBehind"}:
        return "chart-or-custom-draw-review-axes-and-populated-data"
    if kind in {"Row","FlowRow","LazyRow"}:
        return {"FlowRow":"adaptive-wrap-observed","LazyRow":"horizontal-scroll-observed"}.get(kind,
            "row-flex-or-scroll-observed-nearby" if re.search(r"\b(?:weight|horizontalScroll|FlowRow)\s*\(",near) else "row-needs-compact-viewport-review")
    if kind=="fontSize":
        m=re.search(r"fontSize\s*=\s*(\d+(?:\.\d+)?)\s*\.sp",line)
        return "small-text-review" if m and float(m[1])<11 else "font-scale-check"
    if kind in {"height","width","size","requiredHeight","requiredWidth","requiredSize"}:
        m=re.search(r"\(\s*(\d+(?:\.\d+)?)\s*\.dp",line)
        if re.search(r"Spacer\s*\(|Divider\s*\(",line):return "separator-spacing"
        if re.search(r"\bIcon\s*\(",line):return "icon-glyph-not-touch-target"
        if m and float(m[1])<48 and re.search(r"clickable|Button|pointerInput",near):return "check-interactive-minimum-in-context"
        return "bounded-dimension-context-review"
    if kind in {"heightIn","widthIn"}:return "adaptive-bounds-check"
    if kind in {"LazyColumn","LazyVerticalGrid","verticalScroll","horizontalScroll"}:return "scroll-observed"
    return "insets-clipping-keyboard-check"

def main():
    ap=argparse.ArgumentParser()
    ap.add_argument("--out",type=Path,required=True)
    opt=ap.parse_args()
    opt.out.mkdir(parents=True,exist_ok=True)
    all_files=[]; rows=[]
    for f in sorted((ROOT/"app/src/main").rglob("*.kt")):
        path=f.relative_to(ROOT).as_posix()
        if SKIP_DIRS.intersection(f.relative_to(ROOT).parts):continue
        src=f.read_text(encoding="utf-8")
        masked=mask(src)
        if "/ui/" not in path and not UI.search(masked):continue
        lines=src.splitlines()
        scope="?"
        scope_rx=re.compile(r"\b(?:fun|class|object|interface)\s+([A-Za-z_][A-Za-z0-9_]*)")
        scopes=list(scope_rx.finditer(masked)); si=0
        counts=collections.Counter()
        for m in CALL.finditer(masked):
            while si<len(scopes) and scopes[si].start()<m.start():
                scope=scopes[si].group(1);si+=1
            kind=re.sub(r"\s+","",m.group(1))
            ln=masked.count("\n",0,m.start())+1
            col=m.start()-masked.rfind("\n",0,m.start())
            line=lines[ln-1].strip()
            near=masked[max(0,m.start()-250): min(len(src),m.start()+420)]
            rows.append((path,ln,col,scope,kind,classification(kind,line,near,scope),line))
            counts[kind]+=1
        all_files.append({"path":path,"lines":len(lines),"occurrences":dict(counts)})
    with (opt.out/"ui-layout-occurrences.tsv").open("w",encoding="utf-8",newline="") as out:
        w=csv.writer(out,delimiter="\t")
        w.writerow(("kotlin_file","line","column","nearest_declaration","construct","triage","source"))
        w.writerows(rows)
    total=collections.Counter(r[4] for r in rows)
    triage=collections.Counter(r[5] for r in rows)
    result={"method":"Lexical inventory excluding comments/literals. Nearest declaration is contextual, not a parsed compose hierarchy. Triage flags require manual or emulator verification.",
            "files":all_files,"file_count":len(all_files),"occurrence_count":len(rows),
            "by_construct":dict(total),"by_triage":dict(triage)}
    (opt.out/"ui-layout-inventory.json").write_text(json.dumps(result,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
    print(f"{len(all_files)} Kotlin UI files; {len(rows)} relevant occurrences")

if __name__=="__main__":
    main()

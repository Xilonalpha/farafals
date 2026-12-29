"""Run the exact compiled test bytecode, never the Android unit packaging task."""
import hashlib, json, os, pathlib, subprocess, sys
P=pathlib.Path
root=P.cwd().resolve()
temp=P(os.environ["RUNNER_TEMP"]).resolve()
java=P(os.environ["JAVA_HOME"])/"bin"
receipt=json.loads((temp/"terminal-standalone-classpath.json").read_text())
main=P(receipt["mainClasses"]).resolve(strict=True)
unit=P(receipt["unitClasses"]).resolve(strict=True)
for path in (main,unit):
    if not path.is_dir() or not path.is_relative_to(root/"app"/"build"):
        raise ValueError("COMPILED_CLASS_DIRECTORY_NOT_ACTUAL_APP_BUILD")
home=P(receipt["gradleUserHome"]).resolve(strict=True)
modules=home/"caches/modules-2/files-2.1"
def pinned(group, name, version):
    jars=list((modules/group/name/version).glob("*/*.jar"))
    if len(jars)!=1 or jars[0].name!=f"{name}-{version}.jar":
        raise ValueError("EXACT_RUNTIME_ARTIFACT_UNAVAILABLE")
    return jars[0].resolve(strict=True)
junit=pinned("junit","junit","4.13.2")
jsonjar=pinned("org.json","json","20260719")
hamcrest=pinned("org.hamcrest","hamcrest-core","1.3")
compiler=[]
missing=[]
for entry in receipt["compilerLibraries"]:
    p=P(entry)
    if p.exists():
        p=p.resolve(strict=True)
        if not (p.is_file() or p.is_dir()):
            raise ValueError("INVALID_CLASSPATH_ENTRY")
        compiler.append(p)
    else:
        missing.append(entry)
# The actual compiler can include absent optional output directories.
# Retain the exclusion count but no missing path may provide a class.
paths=list(dict.fromkeys([unit,main,jsonjar,junit,hamcrest,*compiler]))
if len(paths)<8 or len(paths)>1200:
    raise ValueError("UNEXPECTED_CLASSPATH_SIZE")
if any(p.suffix.lower() in {".apk",".aab",".apks"} for p in paths):
    raise ValueError("FORBIDDEN_CLASSPATH_ARTIFACT")
def sha_file(p):
    h=hashlib.sha256()
    with p.open("rb") as f:
        for chunk in iter(lambda:f.read(1024*1024),b""): h.update(chunk)
    return h.hexdigest()
def fingerprint(p):
    if p.is_file(): return ["file",p.stat().st_size,sha_file(p)]
    h=hashlib.sha256()
    count=0
    for f in sorted(p.rglob("*"),key=lambda x:x.relative_to(p).as_posix()):
        if f.is_symlink(): raise ValueError("SYMLINK_IN_CLASSPATH_DIRECTORY")
        if f.is_file():
            h.update(json.dumps([f.relative_to(p).as_posix(),f.stat().st_size,sha_file(f)],
                                separators=(",",":")).encode()+b"\n")
            count+=1
    return ["directory",count,h.hexdigest()]
def manifest():
    return [[i,p.name,*fingerprint(p)] for i,p in enumerate(paths)]
before=manifest()
raw=json.dumps(before,separators=(",",":")).encode()
(temp/"terminal-standalone-classpath-manifest.json").write_bytes(raw)
print("ACTUAL_CLASSPATH_CONTENT_SHA256 "+hashlib.sha256(raw).hexdigest(),
      "ENTRIES",len(paths),"ABSENT_OPTIONAL_COMPILER_OUTPUTS",len(missing),flush=True)
cp=os.pathsep.join(map(str,paths))
if len(cp.encode())>100000: raise ValueError("CLASSPATH_ARGUMENT_TOO_LARGE")
launcher=temp/"terminal-standalone-launcher"
launcher.mkdir(exist_ok=False)
source=root/"research/terminal-private-custody-capture-v1/TerminalPrivateCustodyCaptureJUnit.java"
subprocess.run([str(java/"javac"),"-cp",cp,"-d",str(launcher),str(source)],check=True,timeout=60)
try:
    subprocess.run([str(java/"java"),"-cp",str(launcher)+os.pathsep+cp,"TerminalPrivateCustodyCaptureJUnit",
                    str(main),str(unit),str(jsonjar),str(junit)],check=True,timeout=120)
finally:
    if before!=manifest(): raise ValueError("CLASSPATH_CHANGED_DURING_TEST")
    print("ACTUAL_CLASSPATH_CONTENT_UNCHANGED",flush=True)

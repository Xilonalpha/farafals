"""Run the exact compiled test bytecode, never the Android unit packaging task."""
import hashlib, json, os, pathlib, subprocess, sys, re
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
resources=(root/"app"/"src"/"test"/"resources").resolve(strict=True)
fixtures=[
 root/"repair_audit/lot101/sector3.fits",
 root/"repair_audit/lot101/sample.fits",
 resources/"hunter/tic15363900/android-api35-7a1dad9-outcome.json",
 root/"app/src/main/assets/science/tess-response-function-v2.0.csv",
]
for fixture in fixtures:
    if fixture.is_symlink() or not fixture.is_file(): raise ValueError("EXACT_REPOSITORY_FIXTURE_UNAVAILABLE")
paths=list(dict.fromkeys([unit,main,resources,jsonjar,junit,hamcrest,*compiler]))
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
fixture_before=[[str(f.relative_to(root)),f.stat().st_size,sha_file(f)] for f in fixtures]
raw=json.dumps({"classpath":before,"repositoryFixtures":fixture_before},separators=(",",":")).encode()
(temp/"terminal-standalone-classpath-manifest.json").write_bytes(raw)
print("ACTUAL_CLASSPATH_CONTENT_SHA256 "+hashlib.sha256(raw).hexdigest(),
      "ENTRIES",len(paths),"ABSENT_OPTIONAL_COMPILER_OUTPUTS",len(missing),flush=True)
# Exact known compiler distribution (same verified project toolchain).
work=temp/"marginal-bootstrap-refit-v1"
work.mkdir(mode=0o700,exist_ok=False)
prior_repo=root/"research/marginal-generator-predictive-v1"
repo=root/"research/marginal-generator-bootstrap-v1"
url="https://github.com/JetBrains/kotlin/releases/download/v2.0.21/kotlin-compiler-2.0.21.zip"
compiler_sha="0352c0a45bd22f80f6b26e485cd04da8047baa5de54865281fb9f89a4a7bcf2a"
log=work/"compiler-local.log"
zipfile=work/"kotlin.zip"; checksum=work/"kotlin.zip.sha256"
def bounded(args,seconds,stream):
    return subprocess.run(args,stdout=stream,stderr=subprocess.STDOUT,check=True,timeout=seconds)
with log.open("wb") as stream:
    for source,path,cap,seconds in [(url,zipfile,134217728,120),(url+".sha256",checksum,4096,30)]:
        bounded(["curl","--proto","=https","--proto-redir","=https","-fLsS","--retry","0",
                 "--connect-timeout","15","--max-time",str(seconds),"--max-filesize",str(cap),
                 source,"-o",str(path)],seconds+5,stream)
    if checksum.read_text().strip()!=compiler_sha or sha_file(zipfile)!=compiler_sha:
        raise ValueError("OFFICIAL_COMPILER_CHECKSUM")
    bounded(["unzip","-q",str(zipfile),"-d",str(work)],60,stream)
    compiler=work/"kotlinc/bin/kotlinc"
    version=subprocess.check_output([str(compiler),"-version"],stderr=subprocess.STDOUT,timeout=15,text=True)
    if "kotlinc-jvm 2.0.21" not in version:raise ValueError("EXACT_KOTLIN_VERSION")
    derived=work/"ExperimentalTerminal.kt"
    bounded([sys.executable,str(prior_repo/"prepare-marginal.py"),str(derived)],10,stream)
    derived_before=sha_file(derived)
    if derived_before!="9e1b1fc1744e20fb91796877f549d51534430032173d34a239f210699755e006":
        raise ValueError("DERIVED_MARGINAL_GENERATOR_PIN")
    driver=work/"MarginalPredictivePilot.kt"
    bounded([sys.executable,str(repo/"prepare-bootstrap.py"),str(driver)],10,stream)
    driver_before=sha_file(driver)
    if driver_before!="2be17480e2867d06efd0374e71c7816dd4343ccbbac0c32af72ff135b0a78e04":raise ValueError("DERIVED_BOOTSTRAP_DRIVER_PIN")
    cp=os.pathsep.join(map(str,paths))
    if len(cp.encode())>100000: raise ValueError("CLASSPATH_ARGUMENT_TOO_LARGE")
    jar=work/"marginal-driver.jar"
    bounded([str(compiler),"-J-Xmx768m","-jvm-target","17","-no-stdlib","-no-reflect",
             "-Xfriend-paths="+str(main),"-cp",cp,str(derived),str(driver),
             "-d",str(jar)],180,stream)
print("ACTUAL_APP_CLASSES_AND_EXACT_RESEARCH_DRIVER_COMPILED_NO_APK",flush=True)
jar_before=sha_file(jar)
driver_log=work/"diagnostic-local.log"
status=1
try:
    with driver_log.open("wb") as stream:
        result=subprocess.run([str(java/"java"),"-Xmx384m","-cp",str(jar)+os.pathsep+cp,
            "com.synthesis.engine.xilon.MarginalPredictivePilotKt",str(root),str(main)],
            stdout=stream,stderr=subprocess.STDOUT,check=False,timeout=300)
        status=result.returncode
except subprocess.TimeoutExpired:
    print("MARGINAL_BOOTSTRAP_DIAGNOSTIC_STOP_PROCESS_TIMEOUT",flush=True)
    status=124
finally:
    if before!=manifest() or fixture_before!=[[str(f.relative_to(root)),f.stat().st_size,sha_file(f)] for f in fixtures] or derived_before!=sha_file(derived) or driver_before!=sha_file(driver) or jar_before!=sha_file(jar):
        raise ValueError("ACTUAL_SOURCE_OR_CLASS_OR_FIXTURE_CHANGED")
    print("ACTUAL_APP_CLASSES_DERIVED_GENERATOR_AND_FIXTURES_UNCHANGED",flush=True)
counts=[]; complete=0; stops=[]
with driver_log.open("r",encoding="utf-8",errors="replace") as stream:
    for line in stream:
        line=line.rstrip("\r\n")
        m=re.fullmatch(r"MARGINAL_BOOTSTRAP_REFERENCE_COUNTS draws=199 low=(\d{1,3}) high=(\d{1,3}) maximum=(\d{1,3}) flagged=(\d)",line)
        if m:
            low,high,maximum,flagged=map(int,m.groups())
            if not all(0<=x<=199 for x in (low,high,maximum)) or low+high<199 or flagged!=sum(x==0 for x in (low,high,maximum)):
                raise ValueError("AGGREGATE_COUNTS_INVALID")
            counts.append((low,high,maximum,flagged)); print(line,flush=True)
        elif line=="MARGINAL_BOOTSTRAP_DIAGNOSTIC_COMPLETE_NOT_NULL_NOT_FAP_NOT_WORKER":
            complete+=1;print(line,flush=True)
        elif re.fullmatch(r"MARGINAL_BOOTSTRAP_DIAGNOSTIC_STOP_[A-Z_]{1,60}",line):
            stops.append(line);print(line,flush=True)
if status!=0 or complete!=1 or len(counts)!=1 or stops:
    raise ValueError("MARGINAL_BOOTSTRAP_INCOMPLETE_NO_RESULT")

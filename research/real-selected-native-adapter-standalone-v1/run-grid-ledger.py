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
# Exact prior vendor source, native host ABI, no Android packaging.
native=temp/"selected-native-rank-host"
native.mkdir(mode=0o700,exist_ok=False)
bridge=root/"app/src/main/cpp/astropy/bridge.c"
bls=root/"app/src/main/cpp/astropy/bls.c"
native_sources=[bridge,bls]
native_input_before=[sha_file(p) for p in native_sources]
if native_input_before!=["bbae9bdee55e6dd09ef0fe210ad8ec0c1e6e0c05fd30e60d894f4567b224ef86",
    "c278224544ab517de9089183779de5dec7e6e3137ad7d68ac1744be1cb3fda56"]:
    raise ValueError("VENDORED_NATIVE_INPUT_MISMATCH")
cc=P("/usr/bin/gcc-13").resolve(strict=True)
def exact_cmd(args):
    return subprocess.check_output(args,timeout=10,stderr=subprocess.DEVNULL,text=True).strip()
if exact_cmd([str(cc),"-dumpfullversion"])!="13.3.0" or exact_cmd([str(cc),"-dumpmachine"])!="x86_64-linux-gnu":
    raise ValueError("PREREGISTERED_GCC_HOST_TOOLCHAIN_UNAVAILABLE")
jdk=P(os.environ["JAVA_HOME"]).resolve(strict=True)
jni=[jdk/"include/jni.h",jdk/"include/linux/jni_md.h"]
if any(not p.is_file() for p in jni):
    raise ValueError("PREREGISTERED_JNI_HEADERS_UNAVAILABLE")
compiler_before=[sha_file(cc),*[sha_file(p) for p in jni]]
lib=native/"libastropy_bls.so"
build_log=temp/"native-host-build.log"
with build_log.open("wb") as stream:
    subprocess.run([str(cc),"-O2","-ffp-contract=off","-fPIC","-shared","-I"+str(jdk/"include"),
                    "-I"+str(jdk/"include/linux"),str(bridge),"-lm","-o",str(lib)],
                    stdout=stream,stderr=subprocess.STDOUT,check=True,timeout=60)
if not lib.is_file() or lib.is_symlink() or lib.stat().st_size>1048576:
    raise ValueError("HOST_JNI_LIBRARY_UNAVAILABLE_OR_INVALID")
lib_before=sha_file(lib)
print("EXACT_HOST_GCC_13_3_0_X86_64_JNI_SOURCE_BUILD_PASS",flush=True)
print("HOST_TOOLCHAIN_AND_JNI_HEADER_SHA256 "+" ".join(compiler_before),flush=True)
print("HOST_SOURCE_EQUIVALENT_JNI_LIBRARY_SHA256 "+lib_before,flush=True)
cp=os.pathsep.join(map(str,paths))
if len(cp.encode())>100000: raise ValueError("CLASSPATH_ARGUMENT_TOO_LARGE")
launcher=temp/"terminal-standalone-launcher"
launcher.mkdir(exist_ok=False)
source=root/"research/real-selected-native-adapter-standalone-v1/GridLedgerStandaloneJUnit.java"
subprocess.run([str(java/"javac"),"-cp",cp,"-d",str(launcher),str(source)],check=True,timeout=60)
# Actual public-repository regression fixtures, never live downloads or
# protected populations. Child logs remain local; emit only typed statuses.
log=temp/"grid-ledger-actual-unit.log"
status=1
try:
    with log.open("wb") as stream:
        result=subprocess.run([str(java/"java"),"-Djava.library.path="+str(native),"-Dsintesys.research.requireNativeRankProof=true","-cp",str(launcher)+os.pathsep+cp,"GridLedgerStandaloneJUnit",
                        str(main),str(unit),str(resources),str(jsonjar),str(junit),str(hamcrest)],
                        stdout=stream,stderr=subprocess.STDOUT,check=False,timeout=600)
        status=result.returncode
except subprocess.TimeoutExpired:
    print("ACTUAL_JVM_UNIT_TIMEOUT",flush=True)
    status=124
finally:
    if before!=manifest() or fixture_before!=[[str(f.relative_to(root)),f.stat().st_size,sha_file(f)] for f in fixtures]:
        raise ValueError("CLASSPATH_OR_REPOSITORY_FIXTURE_CHANGED_DURING_TEST")
    if native_input_before!=[sha_file(p) for p in native_sources] or compiler_before!=[sha_file(cc),*[sha_file(p) for p in jni]] or lib_before!=sha_file(lib):
        raise ValueError("HOST_NATIVE_INPUT_TOOLCHAIN_OR_BINARY_CHANGED")
    print("ACTUAL_CLASSPATH_AND_REPOSITORY_FIXTURES_UNCHANGED",flush=True)
    print("HOST_NATIVE_INPUT_TOOLCHAIN_AND_BINARY_UNCHANGED",flush=True)
expected=set(re.findall(r'"(com\.synthesis\.[A-Za-z0-9_.]+#[A-Za-z0-9_]+)"',source.read_text()))
assert len(expected)==55
observed={}
markers=set()
allowed={"ACTUAL_JVM_CLASS_RESOURCE_ORIGINS_AND_EXACT_METHODS_PASS",
         "ACTUAL_COMPILED_JVM_UNIT_55_OF_55_PASS_NO_APK",
         "NOT_ROBOLECTRIC_NOT_ANDROID_WORKER_NOT_FAP",
         "REAL_NATIVE_RANK_ADAPTER_SOURCE_EQUIVALENT_PASS_NOT_WORKER_NOT_FAP"}
# The runner can report a failed exact method and Java exception class,
# but never publish private paths/raw data or exception contents.
with log.open("r",encoding="utf-8",errors="replace") as stream:
    for line in stream:
        line=line.rstrip("\r\n")
        if line in allowed:
            if line in markers: raise ValueError("DUPLICATE_UNIT_MARKER")
            markers.add(line);print(line)
        elif line.startswith("GRID_UNIT_METHOD "):
            parts=line.split(" ")
            if len(parts)!=3 or parts[1] not in expected or parts[1] in observed or parts[2] not in ("PASS","FAIL_OR_NOT_EXECUTED"):
                raise ValueError("INVALID_UNIT_METHOD_STATUS")
            observed[parts[1]]=parts[2];print(line)
        elif line.startswith("FAIL_") and len(line)<512 and re.fullmatch(r"FAIL_com\.synthesis\.[A-Za-z0-9_.]+#[A-Za-z0-9_]+_[A-Za-z0-9_.$]+",line):
            print(line)
if status!=0 or markers!=allowed or set(observed)!=expected or any(v!="PASS" for v in observed.values()):
    raise ValueError("EXACT_55_COMPILED_JVM_METHODS_NOT_ALL_PASSED")

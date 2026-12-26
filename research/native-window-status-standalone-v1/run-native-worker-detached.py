# Run only newly added detached native sidecar tests, after exact source compile.
# Execute from validated detached 9bf22ae-based workspace; no APK, no provider, no real FITS.
import pathlib,os,sys,hashlib,subprocess
P=pathlib.Path
root=P.cwd().resolve()
original=root/"research/native-window-status-standalone-v1/run-grid-ledger.py"
raw=original.read_text()
# Reuse validated existing classpath and host toolchain/source compilation prefix.
# Do not open old science FITS merely to fingerprint them.
a=raw.index("fixtures=[\n")
b=raw.index("\nfor fixture in fixtures:",a)
prefix=raw[:a]+"fixtures=[]"+raw[b:raw.index("launcher=temp/\"terminal-standalone-launcher\"")]
assert 'subprocess.run(flags+[str(bridge),str(generated[1])' in prefix
assert 'native_input_before' in prefix
ns={"__name__":"__main__"}
exec(compile(prefix,"EXACT_EXISTING_HOST_PREFIX","exec"),ns)
# All names below refer to the exact compiled app/unit classpath from the existing helper.
temp=ns["temp"]; java=ns["java"]; cp=ns["cp"]; main=ns["main"]; unit=ns["unit"]
status_lib=ns["status_lib"]; sha_file=ns["sha_file"]; before=ns["before"];manifest=ns["manifest"]
launcher=temp/"native-worker-research-detached-launcher"
launcher.mkdir(exist_ok=False)
source=launcher/"NativeWorkerStatusDetachedJUnit.java"
source.write_text("""
import java.nio.file.*;
import org.junit.*;
import org.junit.runner.*;
import org.junit.runner.notification.*;
public final class NativeWorkerStatusDetachedJUnit {
    static void origin(Class<?> c,Path expected) throws Exception {
        Path actual=Path.of(c.getProtectionDomain().getCodeSource().getLocation().toURI()).toRealPath();
        if(!actual.equals(expected.toRealPath()))throw new IllegalStateException("CLASS_ORIGIN");
    }
    public static void main(String[] args) throws Exception {
        if(args.length!=3)throw new IllegalArgumentException("ARGS");
        String method=args[2];
        if(!method.equals("researchNativeSidecarSeparatesZeroStructureAndNonrepresentableWithoutChangingASeal") &&
           !method.equals("researchNativeHostBindingMeasuresActualSealedFlatRank") &&
           !method.equals("researchOriginalReceiptSurvivesSliceWithoutRefitAndCorruptSealCannotBeRewritten") &&
           !method.equals("researchActualOriginalInvocationAndCompanionRetained") &&
           !method.equals("researchCoherentCaptureReturnsActualLocalSurfaceWithoutChangingResult"))throw new IllegalArgumentException("METHOD");
        String name=method.equals("researchCoherentCaptureReturnsActualLocalSurfaceWithoutChangingResult")
            ? "com.synthesis.engine.xilon.HunterCoherentShadowTest"
            : "com.synthesis.service.worker.HunterAlternativeCheckpointTest";
        Class<?> tc=Class.forName(name,false,NativeWorkerStatusDetachedJUnit.class.getClassLoader());
        origin(tc,Path.of(args[1]));
        for(String c:new String[]{
            "com.synthesis.engine.xilon.AstropyBls",
            "com.synthesis.engine.xilon.HunterCoherentShadow",
            "com.synthesis.service.worker.HunterAlternativeCheckpoint",
            "com.synthesis.service.worker.HunterAlternativeCheckpointKt",
            "com.synthesis.service.worker.HunterResearchCustodyCapture",
            "com.synthesis.service.worker.HunterSurveyRunner"})
            origin(Class.forName(c,false,NativeWorkerStatusDetachedJUnit.class.getClassLoader()),Path.of(args[0]));
        if(tc.getDeclaredMethod(method).getAnnotation(Test.class)==null)throw new IllegalStateException("MISSING_TEST");
        Result r=new JUnitCore().run(Request.method(tc,method));
        if(!r.wasSuccessful()||r.getRunCount()!=1||r.getIgnoreCount()!=0||r.getAssumptionFailureCount()!=0) {
            for(Failure f:r.getFailures())System.err.println("FAIL_"+f.getException().getClass().getName()+": "+f.getMessage());
            throw new IllegalStateException("NEW_METHOD_FAILED");
        }
        System.out.println("ACTUAL_COMPILED_NEW_METHOD_PASS "+method);
    }
}
""".lstrip())
subprocess.run([str(java/"javac"),"-cp",cp,"-d",str(launcher),str(source)],check=True,timeout=60)
import re
cmd=[str(java/"java"),"-cp",str(launcher)+os.pathsep+cp]
try:
    for method in ["researchNativeSidecarSeparatesZeroStructureAndNonrepresentableWithoutChangingASeal",
                   "researchNativeHostBindingMeasuresActualSealedFlatRank",
                   "researchOriginalReceiptSurvivesSliceWithoutRefitAndCorruptSealCannotBeRewritten",
                   "researchActualOriginalInvocationAndCompanionRetained",
                   "researchCoherentCaptureReturnsActualLocalSurfaceWithoutChangingResult"]:
        args=cmd[:]
        if method in ("researchNativeHostBindingMeasuresActualSealedFlatRank","researchActualOriginalInvocationAndCompanionRetained"):
            args=[str(java/"java"),
                "-Dsintesys.research.boundAbiPath="+str(status_lib),
                "-Dsintesys.research.boundAbiSha256="+sha_file(status_lib),
                "-cp",str(launcher)+os.pathsep+cp]
        result=subprocess.run(args+["NativeWorkerStatusDetachedJUnit",str(main),str(unit),method],
            check=True,timeout=60,capture_output=True,text=True)
        assert "ACTUAL_COMPILED_NEW_METHOD_PASS "+method in result.stdout
        if method=="researchNativeHostBindingMeasuresActualSealedFlatRank":
            assert "ACTUAL_BOUND_NATIVE_SEALED_RANK_ZERO_PARITY_PASS_NO_WORKER_NO_FAP" in result.stdout
        if method=="researchActualOriginalInvocationAndCompanionRetained":
            assert "ORIGINAL_JNI_INVOCATION_AND_SEPARATE_COMPANION_RETAINED_NO_WORKER_NO_FAP" in result.stdout
        print(result.stdout.strip())
finally:
    assert before==manifest()
    assert ns["native_input_before"]==[sha_file(p) for p in ns["native_sources"]]
    assert ns["compiler_before"]==[sha_file(ns["cc"]),*[sha_file(p) for p in ns["jni"]]]
    assert ns["lib_before"]==[sha_file(p) for p in ns["libs"]]
    assert ns["generated_before"]==[sha_file(p) for p in ns["generated"]]
print("NATIVE_AND_COHERENT_SIDECAR_TESTS_ONLY_NO_APK_NOT_WORKER_NOT_FAP")

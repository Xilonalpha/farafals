"""Use the existing pinned classpath recipe, without rerunning native/FITS experiments."""
import hashlib, pathlib, os, subprocess
P=pathlib.Path
root=P.cwd().resolve()
original=root/"research/native-window-status-standalone-v1/run-grid-ledger.py"
raw=original.read_text()
assert hashlib.sha256(raw.encode()).hexdigest()=="cd38e0a987b5aea297fd8c75b49b57d94b8ec2302a89b048a6b444f0942730bd"
a=raw.index("fixtures=[\n"); b=raw.index("\nfor fixture in fixtures:",a)
prefix=raw[:a]+'fixtures=[resources/"hunter/public-prehistory-s97s98.zip"]'+raw[b:raw.index("# Exact prior vendor source")]
ns={"__name__":"__main__"};exec(compile(prefix,"EXACT_EXISTING_CLASSPATH_PREFIX","exec"),ns)
paths=ns["paths"]; main=ns["main"]; unit=ns["unit"]; java=ns["java"]; temp=ns["temp"]
cp=os.pathsep.join(map(str,paths)); assert len(cp.encode())<100000
launcher=temp/"prehist-custody-junit"
launcher.mkdir(exist_ok=False)
source=launcher/"PrehistoryCustodyJUnit.java"
source.write_text("""
import java.nio.file.*;
import org.junit.*;
import org.junit.runner.*;
import org.junit.runner.notification.*;
public final class PrehistoryCustodyJUnit {
 static void origin(Class<?> c,Path expected) throws Exception {
   Path actual=Path.of(c.getProtectionDomain().getCodeSource().getLocation().toURI()).toRealPath();
   if(!actual.equals(expected.toRealPath()))throw new IllegalStateException("CLASS_ORIGIN");
 }
 public static void main(String[] args) throws Exception {
   if(args.length!=3)throw new IllegalArgumentException("ARGS");
   origin(Class.forName("com.synthesis.service.worker.HunterTargetOutcomeReceipt"),Path.of(args[0]));
   origin(Class.forName("org.json.JSONObject"),Path.of(args[2]));
   String base="com.synthesis.service.worker.";
   Class<?> a=Class.forName(base+"HunterTerminalTraceClosureTest");
   Class<?> b=Class.forName(base+"HunterTargetOutcomeReceiptTest");
   origin(a,Path.of(args[1]));origin(b,Path.of(args[1]));
   String[] names={"archivedTerminalTraceRejectsChangedReasonsOrStatus",
    "explicitPendingLaneCannotBeExportedAsResolved",
    "archivedHistoryRejectsFractionalOrdinalAndFinalLaneMutation",
    "newlyEmittedTraceCanonicallyBindsAllCurrentDetailFields",
    "standardEarlyGateBinaryOnlyWithExactRosterGridAndAllDeclaredLanes"};
   for(int i=0;i<names.length;i++){
     Class<?> tc=i==names.length-1?b:a;
     if(tc.getDeclaredMethod(names[i]).getAnnotation(Test.class)==null)throw new IllegalStateException("MISSING_TEST");
     Result r=new JUnitCore().run(Request.method(tc,names[i]));
     if(!r.wasSuccessful()||r.getRunCount()!=1||r.getIgnoreCount()!=0||r.getAssumptionFailureCount()!=0){
       for(Failure f:r.getFailures())System.err.println(f.getTrace());
       throw new IllegalStateException("ACTUAL_TEST_FAILED");
     }
     System.out.println("ACTUAL_COMPILED_TEST_PASS "+names[i]);
   }
 }
}
""".lstrip())
subprocess.run([str(java/"javac"),"-cp",cp,"-d",str(launcher),str(source)],check=True,timeout=60)
try:
 subprocess.run([str(java/"java"),"-cp",str(launcher)+os.pathsep+cp,"PrehistoryCustodyJUnit",
   str(main),str(unit),str(ns["jsonjar"])],check=True,timeout=120)
finally:
 assert ns["before"]==ns["manifest"]()
print("EXACT_TERMINAL_TRANSITION_BINDING_AND_5_REGRESSIONS_NO_WORKER_NO_APK_NO_FAP")

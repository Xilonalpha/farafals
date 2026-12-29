"""Run only the changed receipt tests with genuine Gradle-compiled classes; no APK, native science, or provider traffic."""
from pathlib import Path
import hashlib,os,subprocess,sys
root=Path.cwd().resolve(); original=root/'research/native-window-status-standalone-v1/run-grid-ledger.py'; raw=original.read_text()
# Reuse the previously verified classpath origin and digest contract, but no
# scientific fixtures or native experiment. Stop before host JNI compilation.
a=raw.index('fixtures=[\n');b=raw.index('\nfor fixture in fixtures:',a);end=raw.index('# Exact prior vendor source, native host ABI, no Android packaging.')
prefix=raw[:a]+'fixtures=[]'+raw[b:end]; ns={'__name__':'__main__'};exec(compile(prefix,'PINNED_EXISTING_CLASSPATH_PREFIX','exec'),ns)
temp,java,main,unit,junit,jsonjar,hamcrest=map(ns.get,['temp','java','main','unit','junit','jsonjar','hamcrest']); paths=ns['paths']; cp=os.pathsep.join(map(str,paths)); assert len(cp.encode())<=100000
launcher=temp/'field-unavailable-junit';launcher.mkdir(exist_ok=False);source=launcher/'FieldUnavailableJUnit.java';source.write_text('''
import java.nio.file.*;
import org.junit.*;
import org.junit.runner.*;
public final class FieldUnavailableJUnit {
  static void origin(Class<?> c,Path expected) throws Exception {
    Path actual=Path.of(c.getProtectionDomain().getCodeSource().getLocation().toURI()).toRealPath();
    if(!actual.equals(expected.toRealPath()))throw new IllegalStateException("CLASS_ORIGIN_"+c.getName());
  }
  public static void main(String[] args) throws Exception {
    origin(Class.forName("com.synthesis.service.worker.HunterTargetOutcomeReceipt",false,FieldUnavailableJUnit.class.getClassLoader()),Path.of(args[0]));
    Class<?> test=Class.forName("com.synthesis.service.worker.HunterUnavailableFieldReceiptTest");origin(test,Path.of(args[1]));
    Class<?> old=Class.forName("com.synthesis.service.worker.HunterTargetOutcomeReceiptTest");origin(old,Path.of(args[1]));
    origin(org.json.JSONObject.class,Path.of(args[2]));origin(org.junit.Test.class,Path.of(args[3]));
    Result r=new JUnitCore().run(test);if(!r.wasSuccessful()||r.getRunCount()!=3||r.getIgnoreCount()!=0||r.getAssumptionFailureCount()!=0){r.getFailures().forEach(x->System.err.println(x));throw new IllegalStateException("NEW_TESTS_FAILED");}
    System.out.println("ACTUAL_COMPILED_FIELD_RECEIPT_3_OF_3_PASS");
    Result previous=new JUnitCore().run(Request.method(old,"standardEarlyGateBinaryOnlyWithExactRosterGridAndAllDeclaredLanes"));
    if(!previous.wasSuccessful()||previous.getRunCount()!=1||previous.getIgnoreCount()!=0||previous.getAssumptionFailureCount()!=0){previous.getFailures().forEach(x->System.err.println(x));throw new IllegalStateException("PRIOR_TERMINAL_GATE_REGRESSION_FAILED");}
    System.out.println("ACTUAL_COMPILED_PRIOR_OPERATIONAL_GATE_PASS");
  }
}
''')
subprocess.run([str(java/'javac'),'-cp',cp,'-d',str(launcher),str(source)],check=True,timeout=60)
try:subprocess.run([str(java/'java'),'-cp',str(launcher)+os.pathsep+cp,'FieldUnavailableJUnit',str(main),str(unit),str(jsonjar),str(junit)],check=True,timeout=120)
finally:assert ns['before']==ns['manifest']()
print('NO_APK_NO_PROVIDER_NO_SCIENTIFIC_CALIBRATION')

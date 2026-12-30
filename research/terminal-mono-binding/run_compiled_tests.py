"""Run exact app-compiled mono custody JUnit, no worker or APK."""
import hashlib,pathlib,os,subprocess
root=pathlib.Path.cwd().resolve(); raw=(root/'research/native-window-status-standalone-v1/run-grid-ledger.py').read_text();assert hashlib.sha256(raw.encode()).hexdigest()=='cd38e0a987b5aea297fd8c75b49b57d94b8ec2302a89b048a6b444f0942730bd'
a=raw.index('fixtures=[\n');b=raw.index('\nfor fixture in fixtures:',a);prefix=raw[:a]+'fixtures=[]'+raw[b:raw.index('# Exact prior vendor source')];ns={'__name__':'__main__'};exec(compile(prefix,'EXACT_EXISTING_CLASSPATH_PREFIX','exec'),ns)
paths=ns['paths'];main=ns['main'];unit=ns['unit'];java=ns['java'];temp=ns['temp'];cp=os.pathsep.join(map(str,paths));assert len(cp.encode())<100000
launcher=temp/'mono-custody-junit';launcher.mkdir(exist_ok=False);source=launcher/'MonoCustodyJUnit.java'
source.write_text('''import java.nio.file.*;
import org.junit.runner.*;
public final class MonoCustodyJUnit {
 static void origin(Class<?> c,Path expected) throws Exception { if(!Path.of(c.getProtectionDomain().getCodeSource().getLocation().toURI()).toRealPath().equals(expected.toRealPath()))throw new IllegalStateException("CLASS_ORIGIN"); }
 public static void main(String[] args) throws Exception {
  origin(Class.forName("com.synthesis.engine.xilon.TessFitsLightCurveEngineKt"),Path.of(args[0]));
  origin(Class.forName("com.synthesis.service.worker.HunterMonoReceipt"),Path.of(args[0]));
  Class<?> bind=Class.forName("com.synthesis.service.worker.HunterMonoTerminalBindingTest");origin(bind,Path.of(args[1]));Result br=new JUnitCore().run(bind);if(!br.wasSuccessful()||br.getRunCount()!=2||br.getIgnoreCount()!=0||br.getAssumptionFailureCount()!=0){br.getFailures().forEach(x->System.err.println(x.getTrace()));throw new IllegalStateException("MONO_BIND_FAILURE");}
  Class<?> c=Class.forName("com.synthesis.engine.xilon.HunterMonoOperandsTest");origin(c,Path.of(args[1]));Result r=new JUnitCore().run(c);
  if(!r.wasSuccessful()||r.getRunCount()!=2||r.getIgnoreCount()!=0||r.getAssumptionFailureCount()!=0){r.getFailures().forEach(x->System.err.println(x.getTrace()));throw new IllegalStateException("MONO_TEST_FAILURE");}
  System.out.println("ACTUAL_COMPILED_MONO_CUSTODY_AND_BINDING_4_TESTS_PASS");
 }
}''')
subprocess.run([str(java/'javac'),'-cp',cp,'-d',str(launcher),str(source)],check=True,timeout=60)
try:subprocess.run([str(java/'java'),'-cp',str(launcher)+os.pathsep+cp,'MonoCustodyJUnit',str(main),str(unit)],check=True,timeout=120)
finally:assert ns['before']==ns['manifest']()

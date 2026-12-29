"""Run exact Gradle-compiled Kotlin tests; no APK, no provider and no real photometry."""
from pathlib import Path
import hashlib,os,subprocess
root=Path.cwd().resolve(); original=root/'research/native-window-status-standalone-v1/run-grid-ledger.py'; raw=original.read_text()
a=raw.index('fixtures=[\n');b=raw.index('\nfor fixture in fixtures:',a);end=raw.index('# Exact prior vendor source, native host ABI, no Android packaging.')
prefix=raw[:a]+'fixtures=[]'+raw[b:end]; ns={'__name__':'__main__'};exec(compile(prefix,'PINNED_EXISTING_CLASSPATH_PREFIX','exec'),ns)
temp,java,main,unit,junit,jsonjar=map(ns.get,['temp','java','main','unit','junit','jsonjar']); paths=ns['paths'];cp=os.pathsep.join(map(str,paths));assert len(cp.encode())<=100000
launcher=temp/'ctoi-research-junit';launcher.mkdir(exist_ok=False);source=launcher/'CtoiResearchJUnit.java';source.write_text('''
import java.nio.file.*;
import org.junit.runner.*;
public final class CtoiResearchJUnit {
  static void origin(Class<?> c,Path expected) throws Exception {
    Path actual=Path.of(c.getProtectionDomain().getCodeSource().getLocation().toURI()).toRealPath();
    if(!actual.equals(expected.toRealPath()))throw new IllegalStateException("CLASS_ORIGIN_"+c.getName());
  }
  public static void main(String[] args) throws Exception {
    String pkg="com.synthesis.service.worker.";
    for(String name:new String[]{"HunterDiscoveryCampaign","HunterCandidateCatalogueMetadataKt","HunterCandidateHostResearchQueue","HunterCandidateHostQueueJournal","HunterFixedBGateCapture"})
      origin(Class.forName(pkg+name,false,CtoiResearchJUnit.class.getClassLoader()),Path.of(args[0]));
    String[] tests={"HunterDiscoveryCampaignTest","HunterCandidateCatalogueMetadataTest","HunterCandidateHostCampaignPolicyTest","HunterCandidateHostResearchQueueTest","HunterFixedBGateCaptureTest"};
    int[] counts={5,7,1,6,3}; int total=0;
    origin(org.json.JSONObject.class,Path.of(args[2]));origin(org.junit.Test.class,Path.of(args[3]));
    for(int i=0;i<tests.length;i++) {
      Class<?> c=Class.forName(pkg+tests[i]); origin(c,Path.of(args[1]));
      Result r=new JUnitCore().run(c);
      if(!r.wasSuccessful()||r.getRunCount()!=counts[i]||r.getIgnoreCount()!=0||r.getAssumptionFailureCount()!=0){r.getFailures().forEach(x->System.err.println(x));throw new IllegalStateException("TEST_FAILED_"+tests[i]);}
      total+=r.getRunCount();System.out.println("ACTUAL_COMPILED_CTOI_TEST "+tests[i]+" "+r.getRunCount()+" PASS");
    }
    Class<?> masked=Class.forName("com.synthesis.engine.xilon.HunterMaskedHoldoutTest");origin(masked,Path.of(args[1]));
    Result mr=new JUnitCore().run(masked);
    if(!mr.wasSuccessful()||mr.getRunCount()!=5||mr.getIgnoreCount()!=0||mr.getAssumptionFailureCount()!=0){mr.getFailures().forEach(x->System.err.println(x));throw new IllegalStateException("MASKED_GATE_CAPTURE_REGRESSION_FAILED");}
    total+=mr.getRunCount();System.out.println("ACTUAL_COMPILED_MASKED_GATE_CAPTURE_TESTS "+mr.getRunCount()+" PASS");
    String[] reviewTests={"HunterThirdAliasTest","HunterReviewGateCustodyTest"};
    int[] reviewCounts={1,3};
    for(int i=0;i<reviewTests.length;i++) {
      Class<?> c=Class.forName("com.synthesis.engine.xilon."+reviewTests[i]);origin(c,Path.of(args[1]));
      Result rr=new JUnitCore().run(c);
      if(!rr.wasSuccessful()||rr.getRunCount()!=reviewCounts[i]||rr.getIgnoreCount()!=0||rr.getAssumptionFailureCount()!=0){rr.getFailures().forEach(x->System.err.println(x));throw new IllegalStateException("SPLIT_ALIAS_GATE_REGRESSION_FAILED_"+reviewTests[i]);}
      total+=rr.getRunCount();System.out.println("ACTUAL_COMPILED_REVIEW_GATE_TEST "+reviewTests[i]+" "+rr.getRunCount()+" PASS");
    }
    Class<?> mt=Class.forName(pkg+"HunterMorphologyOperandsTest");origin(mt,Path.of(args[1]));
    Result mm=new JUnitCore().run(mt);
    if(!mm.wasSuccessful()||mm.getRunCount()!=3||mm.getIgnoreCount()!=0||mm.getAssumptionFailureCount()!=0){mm.getFailures().forEach(x->System.err.println(x));throw new IllegalStateException("MORPHOLOGY_OPERAND_REGRESSION_FAILED");}
    total+=mm.getRunCount();System.out.println("ACTUAL_COMPILED_MORPHOLOGY_OPERAND_TESTS "+mm.getRunCount()+" PASS");
    Class<?> gt=Class.forName(pkg+"HunterGaiaFieldOperandsTest");origin(gt,Path.of(args[1]));
    Result gr=new JUnitCore().run(gt);
    if(!gr.wasSuccessful()||gr.getRunCount()!=3||gr.getIgnoreCount()!=0||gr.getAssumptionFailureCount()!=0){gr.getFailures().forEach(x->System.err.println(x));throw new IllegalStateException("GAIA_FIELD_OPERAND_REGRESSION_FAILED");}
    total+=gr.getRunCount();System.out.println("ACTUAL_COMPILED_GAIA_FIELD_OPERAND_TESTS "+gr.getRunCount()+" PASS");
    Class<?> rt=Class.forName(pkg+"HunterResidualMaskCustodyTest");origin(rt,Path.of(args[1]));
    Result rr=new JUnitCore().run(rt);
    if(!rr.wasSuccessful()||rr.getRunCount()!=3||rr.getIgnoreCount()!=0||rr.getAssumptionFailureCount()!=0){rr.getFailures().forEach(x->System.err.println(x));throw new IllegalStateException("RESIDUAL_MASK_CUSTODY_REGRESSION_FAILED");}
    total+=rr.getRunCount();System.out.println("ACTUAL_COMPILED_RESIDUAL_MASK_CUSTODY_TESTS "+rr.getRunCount()+" PASS");
    Class<?> prior=Class.forName(pkg+"HunterTargetOutcomeReceiptTest");origin(prior,Path.of(args[1]));
    Result r=new JUnitCore().run(Request.method(prior,"standardEarlyGateBinaryOnlyWithExactRosterGridAndAllDeclaredLanes"));
    if(!r.wasSuccessful()||r.getRunCount()!=1||r.getIgnoreCount()!=0||r.getAssumptionFailureCount()!=0){r.getFailures().forEach(x->System.err.println(x));throw new IllegalStateException("PRIOR_TERMINAL_GATE_REGRESSION_FAILED");}
    System.out.println("ACTUAL_COMPILED_CTOI_RESEARCH_"+total+"_TESTS_AND_PRIOR_TERMINAL_GATE_PASS");
  }
}
''')
subprocess.run([str(java/'javac'),'-cp',cp,'-d',str(launcher),str(source)],check=True,timeout=60)
try:subprocess.run([str(java/'java'),'-cp',str(launcher)+os.pathsep+cp,'CtoiResearchJUnit',str(main),str(unit),str(jsonjar),str(junit)],check=True,timeout=240)
finally:assert ns['before']==ns['manifest']()
print('NO_APK_NO_PROVIDER_NO_PROTECTED_FITS_NOT_ANDROID_RUNTIME_NOT_SCIENTIFIC_CALIBRATION')

import java.nio.file.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.*;
import org.junit.runner.notification.*;
import org.junit.runner.manipulation.Filter;

public final class TerminalReceiptAdaptiveJUnit {
    private static final Set<String> EXPECTED = Set.of(
        "terminalRetainedStatusProtocolRejectsFalseLabelsAndMissingLinkedArchive",
        "conditionalOpportunityUsesExactClosedReceiptRouteWithoutInventingFamilyRank",
        "conditionalOpportunitySeparatesAdaptivePassesAndContradictoryBandAbsence",
        "standardWindowGateExplicitlyOmitsOtherwiseAvailableNativeShortBand"
    );
    private static final String TEST = "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest";
    private static void origin(String name, Path expected) throws Exception {
        Class<?> c = Class.forName(name, false, TerminalReceiptAdaptiveJUnit.class.getClassLoader());
        Path actual = Path.of(c.getProtectionDomain().getCodeSource().getLocation().toURI()).toRealPath();
        if (!actual.equals(expected.toRealPath())) throw new IllegalStateException("CLASS_ORIGIN_MISMATCH_" + name);
    }
    public static void main(String[] args) throws Exception {
        if(args.length!=4) throw new IllegalArgumentException("ORIGIN_ARGUMENTS");
        Path main = Path.of(args[0]), unit = Path.of(args[1]);
        origin(TEST, unit);
        for(String c : List.of(
            "com.synthesis.engine.xilon.RawFitsCadence",
            "com.synthesis.engine.xilon.HunterFileSpectrum",
            "com.synthesis.engine.xilon.TessFitsLightCurveEngine",
            "com.synthesis.engine.xilon.HunterCoherentShadow",
            "com.synthesis.service.worker.HunterTargetOutcomeReceipt",
            "com.synthesis.engine.xilon.AstropyBls",
            "com.synthesis.engine.xilon.PlanetHunterPolicy",
            "com.synthesis.service.worker.HunterAlternativeCheckpoint",
            "com.synthesis.service.worker.HunterAlternativeCheckpointKt",
            "com.synthesis.service.worker.HunterResumableTransport")) origin(c, main);
        origin("org.json.JSONObject", Path.of(args[2]));
        origin("org.junit.runner.JUnitCore", Path.of(args[3]));
        Class<?> tc=Class.forName(TEST);
        Set<String> declared=new HashSet<>();
        for(var m:tc.getDeclaredMethods()) if(m.isAnnotationPresent(Test.class)) declared.add(m.getName());
        if(!declared.containsAll(EXPECTED)) throw new IllegalStateException("PINNED_ADAPTIVE_METHODS_MISSING");
        System.out.println("ACTUAL_JVM_CLASS_ORIGINS_AND_EXACT_METHODS_PASS");
        Set<String> started=new HashSet<>(), finished=new HashSet<>(), failed=new HashSet<>();
        List<String> problems=new ArrayList<>();
        JUnitCore core=new JUnitCore();
        core.addListener(new RunListener(){
            private String method(Description d) {
                if(!TEST.equals(d.getClassName()) || !EXPECTED.contains(d.getMethodName())) {
                    problems.add("UNEXPECTED_TEST_DESCRIPTION");
                    return "UNKNOWN";
                }
                return d.getMethodName();
            }
            @Override public void testStarted(Description d) {
                if(!started.add(method(d))) problems.add("DUPLICATE_START");
            }
            @Override public void testFinished(Description d) {
                if(!finished.add(method(d))) problems.add("DUPLICATE_FINISH");
            }
            @Override public void testFailure(Failure f) {
                String m=method(f.getDescription());
                failed.add(m);
                problems.add("FAIL_"+m+"_"+f.getException().getClass().getName());
            }
            @Override public void testAssumptionFailure(Failure f) {
                failed.add(method(f.getDescription()));problems.add("ASSUMPTION_FAILURE");
            }
            @Override public void testIgnored(Description d) {
                failed.add(method(d));problems.add("IGNORED_TEST");
            }
        });
        Filter only=new Filter(){
            @Override public boolean shouldRun(Description d) {
                if(d.isTest()) return TEST.equals(d.getClassName()) && EXPECTED.contains(d.getMethodName());
                for(Description child:d.getChildren()) if(shouldRun(child)) return true;
                return false;
            }
            @Override public String describe(){return "Four preregistered adaptive receipt methods";}
        };
        Result result=core.run(Request.aClass(tc).filterWith(only));
        for(String m:new TreeSet<>(EXPECTED))
            System.out.println("SYNTHETIC_METHOD "+m+" "+(finished.contains(m)&&!failed.contains(m)?"PASS":"FAIL_OR_NOT_EXECUTED"));
        if(!result.wasSuccessful()||result.getRunCount()!=4||result.getIgnoreCount()!=0||
            !started.equals(EXPECTED)||!finished.equals(EXPECTED)||!failed.isEmpty()||!problems.isEmpty()){
            for(String p:problems) System.out.println(p);
            throw new IllegalStateException("EXACT_ADAPTIVE_RECEIPT_METHODS_NOT_ALL_PASSED");
        }
        System.out.println("ACTUAL_COMPILED_ADAPTIVE_RECEIPT_JVM_UNIT_4_OF_4_PASS_NO_APK");
        System.out.println("NOT_ROBOLECTRIC_NOT_ANDROID_WORKER_NOT_FAP");
    }
}

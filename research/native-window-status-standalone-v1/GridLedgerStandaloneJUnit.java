import java.nio.file.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.*;
import org.junit.runner.notification.*;

public final class GridLedgerStandaloneJUnit {
    private static final String TARGET="com.synthesis.service.worker.HunterAlternativeCheckpointTest#actualNativeWindowStatusRetainsLegacyBitsAndDistinguishesZero";
    private static final Set<String> EXPECTED = Set.of(
        TARGET,
        "com.synthesis.service.worker.HunterAlternativeCheckpointTest#resumesExactRankRosterAcrossTimeSlicesAndScopeChanges",
        "com.synthesis.service.worker.HunterAlternativeCheckpointTest#corruptRankMustBeRecomputedBeforeCompletion",
        "com.synthesis.service.worker.HunterAlternativeCheckpointTest#nativeEvidenceRetainsLowerRankRepeatWithoutSelectingOnB",
        "com.synthesis.service.worker.HunterAlternativeCheckpointTest#exactByteCommitDoesNotRequireJsonPropertyOrder",
        "com.synthesis.service.worker.HunterAlternativeCheckpointTest#actualFixedRefitExposesMeasuredZeroAndUnavailableSeparately",
        "com.synthesis.service.worker.HunterAlternativeCheckpointTest#actualRankASealPrecedesBAndSurvivesSliceAndCorruption",
        "com.synthesis.service.worker.HunterAlternativeCheckpointTest#unavailableRankAndNativeNoBoxDoNotBecomeZeroOrReuseOldJournal",
        "com.synthesis.service.worker.HunterAlternativeCheckpointTest#invalidBAndCancellationCannotProduceCompletedRank",
        "com.synthesis.service.worker.HunterAlternativeCheckpointTest#coherentRawGainExposedOnlyAfterCompletedLocalSearch",
        "com.synthesis.engine.xilon.HunterBlsCheckpointTest#renewableComputeChunksYieldAtDurableWallBoundaryAndResumeExactSpectrum",
        "com.synthesis.engine.xilon.HunterBlsCheckpointTest#optimizedBlsRetainsEveryLegacyPeriodScoreAndFirstMaximum",
        "com.synthesis.engine.xilon.HunterBlsCheckpointTest#halfCellReviewHasNestedGridAndIndependentCheckpointIdentity",
        "com.synthesis.engine.xilon.HunterBlsCheckpointTest#fileSpectrumResumesPastFormerCapWithoutTruncatingGlobalStatistics",
        "com.synthesis.engine.xilon.HunterBlsCheckpointTest#fileSpectrumMatchesUninterruptedBlsOnRealFits",
        "com.synthesis.engine.xilon.HunterBlsCheckpointTest#interruptionImmediatelyAfterDurableGridCommitRestoresExactFitsCoverage",
        "com.synthesis.engine.xilon.HunterBlsCheckpointTest#checksumConsistentButScientificallyInvalidManifestRecomputes",
        "com.synthesis.engine.xilon.HunterBlsCheckpointTest#zeroSpectrumRequiresCanonicalEmptyWinnerAndCancellationKeepsCommittedPair",
        "com.synthesis.engine.xilon.HunterBlsCheckpointTest#legacyPrefixCannotBeImportedWithInvalidFirstMaximumOrEmptySentinel",
        "com.synthesis.engine.xilon.HunterBlsCheckpointTest#archivedFitsReplayIsExactlyEqualAcrossRestarts",
        "com.synthesis.engine.xilon.HunterBlsCheckpointTest#completedOrderedSpectrumReadbackBindsActualScoresAndSurvivesResume",
        "com.synthesis.engine.xilon.HunterBlsCheckpointTest#orderedSpectrumReadbackDistinguishesTiesAllZeroAndChangedOrdinalOrder",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#priorityPlanRetainsEveryEligibleTicWithUnknownPrecisionAndStableIdentity",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#completedGridUsesUncensoredScoresAndNeverCombinesLaneStatistics",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#denseAlternativeIsSeparateEvenWithSameSignalResidueDefinition",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#missingInvalidAndPartialScoresNeverBecomeZero",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#duplicateInputsDoNotInventAdditionalTrialsAndConflictsWithholdLaneSummary",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#resolutionAndRangeConflictsCannotSilentlyShareObservedLane",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#operationalRosterDigestBindsOrderingExclusionsAndBuildWithoutClaimingFrozenNulls",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#partialAttemptRetainsCompletedGridsAndExplainsUnvisitedLanesWithoutCertifyingFamily",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#appendOnlyTransitionHistoryRetainsOverwrittenLaneAndBranchSkip",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#terminalContractOnlyReturnsMaximumForExactCompleteHomogeneousEvidence",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#realOperationalReturnIsNotAFullFamilyMaximumAndReviewScopeIsVerified",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#standardEarlyGateBinaryOnlyWithExactRosterGridAndAllDeclaredLanes",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#noSignalIsNotCalibratedNegative",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#dedupNotificationAndCommitRemainSeparate",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#pendingUnknownsRemainNullAndGridIncomplete",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#receiptReaderChecksDigestAndPreservesCorruptBytes",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#exactCursorPrecommitRecoveryIsIdempotentAndDoesNotInventScience",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#realApi35Tic15363900ReceiptIsPermanentRegression",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#orderedReadbackRetainsScopeWithoutInventingZeroOrFamilyScore",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#sealedUnrankableZeroRetainsOperationalBinaryNotRank",
        "com.synthesis.engine.xilon.HunterBlsCheckpointTest#retainedRawGridResumesCopyAndVerifiesAfterTargetCheckpointCleanup",
        "com.synthesis.engine.xilon.HunterBlsCheckpointTest#retainedRawGridResourceFailureNeverPublishesAndZeroConventionSurvives",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#terminalPrecommitRawGridCustodyReopensAfterCheckpointDeletionAndRejectsMissingBytes",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#cadencePreimageDigestsPreserveOrderOptionalCadenceIdsAndCancellation",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#reconstructsProductMaskAndAdaptiveOrdinalMetadataButNotOriginalRows",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#reconstructsReturnedSelectedRankOrdinalsAndSealedPayloadsWithoutSearching",
        "com.synthesis.engine.xilon.HunterBlsCheckpointTest#archivedRealFitsPairBindsActualOrderedGridCustodyAndReceiptAfterCleanup",
        "com.synthesis.engine.xilon.HunterBlsCheckpointTest#actualWindowCountsMatchFixedTrialAndSurviveInterruptedScoreCommit",
        "com.synthesis.engine.xilon.HunterBlsCheckpointTest#windowCountCheckpointDistinguishesZeroNoInformationNonrepresentableAndLegacy",
        "com.synthesis.engine.xilon.HunterBlsCheckpointTest#retainedWindowStatusWordsResumeAndVerifyIndependentlyAfterCleanup",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#terminalRetainedStatusProtocolRejectsFalseLabelsAndMissingLinkedArchive",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#conditionalOpportunityUsesExactClosedReceiptRouteWithoutInventingFamilyRank",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#conditionalOpportunitySeparatesAdaptivePassesAndContradictoryBandAbsence",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest#standardWindowGateExplicitlyOmitsOtherwiseAvailableNativeShortBand"
    );
    private static final List<String> TESTS = List.of(
        "com.synthesis.service.worker.HunterAlternativeCheckpointTest",
        "com.synthesis.engine.xilon.HunterBlsCheckpointTest",
        "com.synthesis.service.worker.HunterTargetOutcomeReceiptTest"
    );
    private static void origin(String name, Path expected) throws Exception {
        Class<?> c = Class.forName(name, false, GridLedgerStandaloneJUnit.class.getClassLoader());
        Path actual = Path.of(c.getProtectionDomain().getCodeSource().getLocation().toURI()).toRealPath();
        if (!actual.equals(expected.toRealPath())) throw new IllegalStateException("CLASS_ORIGIN_MISMATCH_" + name);
    }
    public static void main(String[] args) throws Exception {
        if(args.length!=6) throw new IllegalArgumentException("ORIGIN_ARGUMENTS");
        Path main = Path.of(args[0]), unit = Path.of(args[1]), resources=Path.of(args[2]);
        for(String t:TESTS)origin(t,unit);
        for(String c : List.of(
            "com.synthesis.engine.xilon.RawFitsCadence",
            "com.synthesis.engine.xilon.HunterChronologicalSpace",
            "com.synthesis.engine.xilon.TessFitsLightCurveEngine",
            "com.synthesis.engine.xilon.HunterCoherentShadow",
            "com.synthesis.engine.xilon.AstropyBls",
            "com.synthesis.engine.xilon.PlanetHunterPolicy",
            "com.synthesis.engine.xilon.HunterFileSpectrum",
            "com.synthesis.engine.xilon.HunterBlsCheckpoint",
            "com.synthesis.service.worker.HunterAlternativeCheckpoint",
            "com.synthesis.service.worker.HunterAlternativeCheckpointKt",
            "com.synthesis.service.worker.HunterResumableTransport",
            "com.synthesis.service.worker.HunterTargetOutcomeReceipt",
            "com.synthesis.service.worker.HunterSurveyRunner")) origin(c, main);
        origin("org.json.JSONObject", Path.of(args[3]));
        origin("org.junit.runner.JUnitCore", Path.of(args[4]));
        origin("org.hamcrest.Matcher",Path.of(args[5]));
        String resource="hunter/tic15363900/android-api35-7a1dad9-outcome.json";
        var url=GridLedgerStandaloneJUnit.class.getClassLoader().getResource(resource);
        if(url==null||!url.getProtocol().equals("file")||
            !Path.of(url.toURI()).toRealPath().equals(resources.resolve(resource).toRealPath()))
            throw new IllegalStateException("EXACT_TEST_RESOURCE_ORIGIN_MISMATCH");
        List<Class<?>> classes=new ArrayList<>();
        Set<String> declared=new HashSet<>();
        for(String name:TESTS) {
            Class<?> tc=Class.forName(name);classes.add(tc);
            for(var m:tc.getDeclaredMethods())if(m.isAnnotationPresent(Test.class))
                declared.add(name+"#"+m.getName());
        }
        if(!declared.equals(EXPECTED)||EXPECTED.size()!=56)throw new IllegalStateException("EXACT_56_DECLARED_METHODS_MISMATCH");
        System.out.println("ACTUAL_JVM_CLASS_RESOURCE_ORIGINS_AND_EXACT_METHODS_PASS");
        Set<String> started=new HashSet<>(),finished=new HashSet<>(),failed=new HashSet<>();
        List<String> problems=new ArrayList<>();
        JUnitCore core=new JUnitCore();
        core.addListener(new RunListener(){
            private String method(Description d) {
                String key=d.getClassName()+"#"+d.getMethodName();
                if(!TARGET.equals(key)){problems.add("UNEXPECTED_TEST_DESCRIPTION");return "UNKNOWN";}
                return key;
            }
            @Override public void testStarted(Description d){if(!started.add(method(d)))problems.add("DUPLICATE_START");}
            @Override public void testFinished(Description d){if(!finished.add(method(d)))problems.add("DUPLICATE_FINISH");}
            @Override public void testFailure(Failure f){String m=method(f.getDescription());failed.add(m);problems.add("FAIL_"+m+"_"+f.getException().getClass().getName());}
            @Override public void testAssumptionFailure(Failure f){failed.add(method(f.getDescription()));problems.add("ASSUMPTION_FAILURE");}
            @Override public void testIgnored(Description d){failed.add(method(d));problems.add("IGNORED_TEST");}
        });
        Result result=core.run(Request.method(classes.get(0),TARGET.substring(TARGET.indexOf('#')+1)));
        for(String m:List.of(TARGET))
            System.out.println("GRID_UNIT_METHOD "+m+" "+(finished.contains(m)&&!failed.contains(m)?"PASS":"FAIL_OR_NOT_EXECUTED"));
        if(!result.wasSuccessful()||result.getRunCount()!=1||result.getIgnoreCount()!=0||
            !started.equals(Set.of(TARGET))||!finished.equals(Set.of(TARGET))||!failed.isEmpty()||!problems.isEmpty()){
            for(String p:problems)System.out.println(p);
            throw new IllegalStateException("EXACT_NEW_NATIVE_STATUS_METHOD_NOT_PASSED");
        }
        System.out.println("ACTUAL_COMPILED_JVM_NEW_NATIVE_STATUS_METHOD_PASS_NO_APK");
        System.out.println("NOT_ROBOLECTRIC_NOT_ANDROID_WORKER_NOT_FAP");
    }
}

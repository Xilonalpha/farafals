package com.synthesis.engine.xilon
import java.io.DataInputStream
import java.io.FileInputStream
import org.json.JSONObject
private fun serialize(result:HunterHeldoutStack.CoherentReview,estimated:HunterNoiseEstimator.Estimate,
                      aReferenceDepth:Double,period:Double,epoch:Double,duration:Double):JSONObject {
    val receipt=JSONObject().put("scope","FIXED_A_JOINT_CONTROL_STACK_REVIEW_ONLY")
        .put("fapStatus","UNAVAILABLE_NOT_ESTIMATED").put("promotion",false)
        .put("nominationUsesHoldoutFlux",false)
                    fun finite(x: Double?): Any = x?.takeIf{it.isFinite()} ?: JSONObject.NULL
                    fun evidence(value: HunterHeldoutStack.Evidence?): Any = value?.let {
                        JSONObject().put("sectors",org.json.JSONArray(it.sectors))
                            .put("signedDepthPpm",finite(it.depth*1e6))
                            .put("conditionalErrorUpperBoundUnknownSectorCovariancePpm",
                                finite(it.covarianceAgnosticConditionalErrorUpperBound*1e6))
                            .put("independenceOnlyConditionalErrorPpm",finite(it.independenceOnlyConditionalError*1e6))
                            .put("minSectorDepthPpm",finite(it.minimumDepth*1e6))
                            .put("maxSectorDepthPpm",finite(it.maximumDepth*1e6))
                    } ?: JSONObject.NULL
                    // No arbitrary observing target or score is imposed by the
                    // worker. A caller may specify an explicit ObservationGoal
                    // to the numerical API; in this receipt retain the exact
                    // information inputs for an idealized planning computation.
                    val detectability=HunterHeldoutStack.detectability(result,aReferenceDepth,null)
                    receipt.put("detectabilityStatus",detectability.status)
                        .put("detectability",JSONObject()
                            .put("scope","FIXED_A_CONDITIONAL_INFORMATION_NO_PROMOTION_NO_FAP")
                            .put("status",detectability.status)
                            .put("referenceDepthPpm",finite(detectability.referenceDepth?.times(1e6)))
                            .put("referenceDepthOrigin","A_ONLY_BOX_NOMINATION_NOT_CONFIRMED")
                            .put("informationUnits","inverse_fractional_relative_flux_squared")
                            .put("coverageMeaning","selected_sector_fit_and_sampled_template_support_not_full_transit_coverage")
                            .put("sectors",org.json.JSONArray(detectability.sectors.map { ds ->
                                JSONObject().put("sector",ds.sector).put("rows",ds.rows)
                                    .put("primaryTemplateRows",ds.primaryTemplateRows)
                                    .put("coveredPrimarySectorWindows",ds.coveredPrimarySectorWindows)
                                    .put("conditionalDepthErrorPpm",finite(ds.conditionalDepthError*1e6))
                                    .put("conditionalDepthInformation",finite(ds.conditionalDepthInformation))
                                    .put("expectedConditionalScoreAtAReferenceDepth",finite(ds.expectedConditionalScoreAtReferenceDepth))
                            }))
                            .put("primary",evidence(detectability.primary))
                            .put("independenceOnlyDepthInformation",finite(detectability.independenceOnlyDepthInformation))
                            .put("conservativeDepthInformationLowerBound",finite(detectability.conservativeDepthInformationLowerBound))
                            .put("independenceOnlyExpectedConditionalScore",finite(detectability.independenceOnlyExpectedConditionalScore))
                            .put("conservativeExpectedConditionalScore",finite(detectability.conservativeExpectedConditionalScore))
                            .put("actualWithinSectorConditionalInformation",finite(detectability.actualWithinSectorConditionalInformation))
                            .put("goal",detectability.requirement.let { requirement ->
                                JSONObject().put("status",requirement.status)
                                    .put("requestedMaximumConditionalDepthErrorPpm",
                                        finite(requirement.requested?.maximumConditionalDepthError?.times(1e6)))
                                    .put("requestedMinimumExpectedConditionalScore",
                                        finite(requirement.requested?.minimumExpectedConditionalScore))
                                    .put("targetConditionalDepthErrorPpm",finite(requirement.targetConditionalDepthError?.times(1e6)))
                                    .put("targetDepthInformation",finite(requirement.targetDepthInformation))
                                    .put("conditionalGoalMetUnderErrorUpperBound",
                                        requirement.conditionalGoalMetUnderErrorUpperBound ?: JSONObject.NULL)
                                    .put("additionalIndependentDepthInformation",finite(requirement.additionalIndependentDepthInformation))
                                    .put("equivalentAdditionalCurrentInformationBlocks",finite(requirement.equivalentAdditionalCurrentInformationBlocks))
                            })
                            .put("additionalInformationBasis",when {
                                detectability.primary==null -> "UNAVAILABLE_INCOMPLETE_OR_INVALID_OBSERVATIONS"
                                detectability.actualWithinSectorConditionalInformation==null ->
                                    "UNAVAILABLE_UNKNOWN_CROSS_SECTOR_DEPENDENCE"
                                else -> "SINGLE_SECTOR_IDEALIZED_FUTURE_INDEPENDENCE_ONLY"
                            })
                            .put("futureObservationCount","UNAVAILABLE_NO_FUTURE_COVARIANCE_OR_COVERAGE"))
                    receipt.put("status",result.status).put("allSelectedSectorsFit",result.allSelectedSectorsFit)
                        .put("periodDays",period).put("epochBtjd",epoch).put("durationHours",duration)
                        .put("A_noiseAmplitudePpm",finite(estimated.noise.amplitude*1e6))
                        .put("A_noiseCorrelationDays",finite(estimated.noise.correlationDays))
                        .put("A_noiseJitterPpm",finite(estimated.noise.jitter*1e6))
                        .put("A_covarianceFitAtBoundary",estimated.boundary)
                        .put("B_sectors",org.json.JSONArray(result.sectors.map { sector ->
                            JSONObject().put("sector",sector.sector).put("fit",sector.fit?.let { f ->
                                JSONObject().put("rows",f.rows).put("phases",org.json.JSONArray(f.phases.map { phase ->
                                    JSONObject().put("phase",phase.phase).put("coveredWindows",phase.coveredWindows)
                                        .put("templateRows",phase.templateRows).put("signedDepthPpm",finite(phase.signedDepth*1e6))
                                        .put("conditionalErrorPpm",finite(phase.conditionalError*1e6))
                                        .put("primaryMinusControlPpm",finite(phase.primaryMinusControlDepth?.times(1e6)))
                                        .put("differenceConditionalErrorPpm",finite(phase.differenceConditionalError?.times(1e6)))
                                })).put("cycleConsistency",f.cycleConsistency?.let { consistency ->
                                    JSONObject().put("scope","A_FROZEN_NEAREST_CYCLE_INNOVATION_BLOCKS_REVIEW_ONLY")
                                        .put("conditionalPrimaryScore",finite(consistency.conditionalPrimaryScore))
                                        .put("primaryInformation",finite(consistency.primaryInformation))
                                        .put("sumObservedScore",finite(consistency.sumObservedScore))
                                        .put("cycles",org.json.JSONArray(consistency.cycles.map { c ->
                                            JSONObject().put("cycle",c.cycle).put("rows",c.rows)
                                                .put("primaryTemplateRows",c.primaryTemplateRows)
                                                .put("informationFraction",finite(c.informationFraction))
                                                .put("observedScore",finite(c.observedScore))
                                                .put("expectedScore",finite(c.expectedScore))
                                                .put("consistencyResidual",finite(c.consistencyResidual))
                                                .put("conditionalResidualError",finite(c.conditionalResidualError))
                                                .put("leaveOneInnovationBlockDepthPpm",finite(c.leaveOneBlockDepth?.times(1e6)))
                                                .put("leaveOneInnovationBlockConditionalErrorPpm",finite(c.leaveOneBlockConditionalError?.times(1e6)))
                                        }))
                                } ?: JSONObject.NULL)
                            } ?: JSONObject.NULL)
                        }))
                        .put("pooledCycles",result.pooledCycles?.let { pooled ->
                            JSONObject().put("scope","FIXED_A_COMMON_DEPTH_UNKNOWN_CROSS_SECTOR_COVARIANCE_REVIEW_ONLY")
                                .put("primary",evidence(pooled.primary))
                                .put("conservativeConditionalScore",finite(pooled.conservativeConditionalScore))
                                .put("independenceOnlyConditionalScore",finite(pooled.independenceOnlyConditionalScore))
                                .put("sumObservedDepthContributionPpm",finite(pooled.sumObservedDepthContribution*1e6))
                                .put("cycles",org.json.JSONArray(pooled.cycles.map { c ->
                                    JSONObject().put("sector",c.sector).put("cycle",c.cycle).put("rows",c.rows)
                                        .put("primaryTemplateRows",c.primaryTemplateRows)
                                        .put("informationFraction",finite(c.informationFraction))
                                        .put("observedDepthContributionPpm",finite(c.observedDepthContribution*1e6))
                                        .put("expectedDepthContributionPpm",finite(c.expectedDepthContribution*1e6))
                                        .put("commonDepthResidualPpm",finite(c.commonDepthResidual*1e6))
                                        .put("residualErrorUpperBoundUnknownSectorCovariancePpm",
                                            finite(c.residualErrorUpperBoundUnknownSectorCovariance*1e6))
                                        .put("independenceOnlyResidualErrorPpm",finite(c.independenceOnlyResidualError*1e6))
                                        .put("excludeInnovationBlock",evidence(c.excludeInnovationBlock))
                                }))
                        } ?: JSONObject.NULL)
                        .put("fixedPhaseStack",org.json.JSONArray(result.phases.map { phase ->
                            JSONObject().put("phase",phase.phase).put("coveredSectorWindows",phase.coveredSectorWindows)
                                .put("signedDepth",evidence(phase.signedDepth))
                                .put("primaryMinusControl",evidence(phase.primaryMinusControl))
                                .put("leaveOneSectorOut",org.json.JSONArray(phase.leaveOneSectorOut.map(::evidence)))
                        }))
    return receipt
}
fun main(args:Array<String>){
 val rows=linkedMapOf<Pair<Int,Char>,List<RawFitsCadence>>()
 DataInputStream(FileInputStream(args[0])).use { r ->
  require(r.readInt()==2)
  repeat(2){
   val di=r.readInt()
   repeat(2){
    val side=r.readUnsignedByte().toChar();val n=r.readInt()
    rows[di to side]=List(n){val t=r.readDouble();val y=r.readDouble();val e=r.readDouble();RawFitsCadence(t,1+y,y,e)}
   }
  }
  val prior=r.readInt();require(prior==6);repeat(prior){r.readInt();r.readInt();r.readDouble();r.readDouble();r.readDouble()}
  require(r.read()==-1)
 }
 DataInputStream(FileInputStream(args[1])).use { r ->
  require(r.readInt()==5)
  repeat(5){
   val i=r.readInt();val di=r.readInt();val sa=r.readInt();val sb=r.readInt()
   val p=r.readDouble();val e=r.readDouble();val h=r.readDouble();val d=r.readDouble()
   val a=rows.getValue(di to 'A');val b=rows.getValue(di to 'B');val exposure=120.0/86400
   val est=checkNotNull(HunterNoiseEstimator.estimate(a,p,e,h/24,exposure))
   val stack=HunterHeldoutStack.coherentReview(listOf(HunterHeldoutStack.SectorInterval(sa,a.first().btjd,a.last().btjd)),listOf(HunterHeldoutStack.SectorInput(sb,b)),p,e,h/24,exposure,est.noise)
   val out=JSONObject().put("clock_index",i).put("stack",serialize(stack,est,d,p,e,h))
      .put("A_profileLogLikelihood",est.logLikelihood).put("A_whiteProfileLogLikelihood",est.whiteLogLikelihood)
      .put("A_outOfTransitRows",est.rows).put("trials",est.trials).put("whiteComparatorJitterPpm",est.whiteNoise.jitter*1e6)
      .put("amplitudeUpper",est.amplitudeUpper).put("jitterUpper",est.jitterUpper)
      .put("tauLowerDays",est.tauLowerDays).put("tauUpperDays",est.tauUpperDays)
      .put("B_covarianceLogLikelihood",HunterNoiseEstimator.evaluate(b,p,e,h/24,exposure,est.noise))
      .put("B_whiteLogLikelihood",HunterNoiseEstimator.evaluate(b,p,e,h/24,exposure,est.whiteNoise))
   println(out)
  }
  require(r.read()==-1)
 }
}

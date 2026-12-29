"""Generate observation-only diagnostic from the exact failed synthetic source.
No fixture, production math, threshold, real-data path, or acceptance adjustment.
"""
import hashlib,pathlib,sys
original=pathlib.Path(sys.argv[1]).read_bytes()
assert hashlib.sha256(original).hexdigest()=="5bbcf50f3c92425438de66243fd6d9175c978c0aa916c747764339ab6029ad8c"
s=original.decode("utf-8")
labels=[]
def mark(x):
 if x not in labels:labels.append(x)
 return "    diagnosticStage=DiagnosticStage."+x+"\n"
def insert(anchor,label):
 global s
 assert s.count(anchor)==1,(label,s.count(anchor))
 s=s.replace(anchor,mark(label)+anchor,1)
def replace(a,b):
 global s
 assert s.count(a)==1,s.count(a)
 s=s.replace(a,b,1)
# Instrument only the exact existing wrapper stages; scientific calls unchanged.
for a,l in [
("    val w=requireNotNull(HunterResiduals.periodWindow(span(a.rows),bSpan,1))","A_WINDOW"),
("    check(w.gridPoints>=2&&w.requiredGridPoints<=Int.MAX_VALUE)","A_GRID_BOUNDS"),
("    val z=requireNotNull(engine.scanBoxLeastSquares(a.rows,w.minimum,w.maximum,w.gridPoints,","A_SCAN"),
("    val d=HunterResiduals.depthGate(z.transitDepthPpm)","A_DEPTH_GATE"),
("    val m=geometry(z)&&morphology(engine,a.rows,z.bestPeriodDays,z.bestEpochBtjd,z.transitDurationHours)","A_MORPHOLOGY"),
("    return SealedA(w,z,qualifies(z,w),d,m)","A_QUALIFIER"),
("    val z=s.fit;if(!geometry(z))return null","B_GEOMETRY"),
("    val m=morphology(engine,b.rows,p,t,h)","B_MORPHOLOGY"),
("    val r=HunterMaskedHoldout.evaluate(b.rows,t,p,h,d,b.excluded==0,","B_MASKED_HOLDOUT"),
("    val repeat=HunterResiduals.passesRepeat(1,base)","B_REPEAT"),
("    val split=HunterResiduals.passesSplit(HunterResiduals.splitHoldout(b.rows,HunterEphemeris(tic,p,t,h),d))","B_SPLIT"),
("    val alias=thirdAliasConflict(a.rows,b.rows,t,p,h,d,1)","B_ALIAS"),
("    val shadow=HunterCoherentShadow.signedDepth(b.rows,HunterShadowBox(p,t,h/24,d,0.0),0.0)","B_SIGNED_SHADOW"),
("    val gate=s.qualified&&s.depthGate==HunterResiduals.DepthGate.WITHIN&&a.excluded==0&&b.excluded==0&&","B_NUMERIC_GATE"),
("    if(!s.qualified||!geometry(s.fit))return null","COHERENT_ELIGIBILITY"),
("    val n=HunterNoiseEstimator.estimate(a.rows,z.bestPeriodDays,z.bestEpochBtjd,z.transitDurationHours/24,120.0/86400)?:return null","COHERENT_A_NOISE"),
("    return HunterHeldoutStack.coherentReview(listOf(HunterHeldoutStack.SectorInterval(aSector,a.rows.first().btjd,a.rows.last().btjd)),","COHERENT_FIXED_B_REVIEW"),
("    val w=requireNotNull(HunterResiduals.periodWindow(a.rows.last().btjd-a.rows.first().btjd,bSpan,1,false))","DIRECT_A_WINDOW"),
("    check(w==s.window)","DIRECT_A_WINDOW_PARITY"),
("    val z=requireNotNull(e.scanBoxLeastSquares(a.rows,w.minimum,w.maximum,w.gridPoints,","DIRECT_A_SCAN"),
("    check(z==s.fit) // Includes complete spectrum, fit, diagnostic box, SDE and status.","DIRECT_A_OUTPUT_PARITY"),
("    check(s.qualified==q&&s.depthGate==HunterResiduals.depthGate(z.transitDepthPpm))","DIRECT_A_QUALIFIER_PARITY"),
("    val z=s.fit;if(!geometry(z)){check(f==null);return};checkNotNull(f)","DIRECT_B_GEOMETRY_PARITY"),
("    val baseline=predictSector(b.rows,t,p,h,d)","DIRECT_B_PREDICT"),
("    check(baseline==f.baseline && f.repeat==HunterResiduals.passesRepeat(1,baseline))","DIRECT_B_BASELINE_PARITY"),
("    val am=e.computeOddEvenAndSecondary(a.rows,p,t,h)","DIRECT_B_MORPHOLOGY_CALLS"),
("    check(s.morphology==PlanetHunterPolicy.passesVeto(am.oddEvenSigmaDiff,am.secondarySnr))","DIRECT_A_MORPHOLOGY_PARITY"),
("    check(f.veto==PlanetHunterPolicy.passesVeto(bm.oddEvenSigmaDiff,bm.secondarySnr))","DIRECT_B_MORPHOLOGY_PARITY"),
("    val masked=HunterMaskedHoldout.evaluate(b.rows,t,p,h,d,b.excluded==0,{rr->","DIRECT_B_MASKED_HOLDOUT"),
("    check(f.masked==masked)","DIRECT_B_MASKED_PARITY"),
("    check(f.split==HunterResiduals.passesSplit(HunterResiduals.splitHoldout(b.rows,HunterEphemeris(tic,p,t,h),d)))","DIRECT_B_SPLIT_PARITY"),
("    check(f.alias==thirdAliasConflict(a.rows,b.rows,t,p,h,d,1) && f.shadow==","DIRECT_B_ALIAS_SHADOW_PARITY"),
("    check(f.strictNumeric==(s.qualified&&s.depthGate==HunterResiduals.DepthGate.WITHIN&&a.excluded==0&&b.excluded==0&&","DIRECT_B_GATE_PARITY"),
("    if(!s.qualified||!geometry(s.fit)){check(c==null);return}","DIRECT_COHERENT_ELIGIBILITY_PARITY"),
("    val n=HunterNoiseEstimator.estimate(a.rows,p,t,h,120.0/86400,{})","DIRECT_COHERENT_A_NOISE"),
("    val direct=n?.let{HunterHeldoutStack.coherentReview(","DIRECT_COHERENT_FIXED_B_REVIEW"),
("    check(c==direct)","DIRECT_COHERENT_REVIEW_PARITY"),
("    check(a.rows.last().btjd<b.rows.first().btjd)","A_B_CHRONOLOGY"),
("    val sa=search(adapter,a,span(b.rows));val seal=digest(sa)","A_SEARCH_AND_SEAL"),
("    check(digest(sa)==seal)","A_SEAL_UNCHANGED"),
("    val s=evaluate(1,1,2,build(100.0),build(106.0))","SYNTHETIC_FIXTURE_EVALUATE"),
]:
 insert(a,l)
# Decompose the identical final compound assertions only to identify which
# existing conjunct failed. Predicate and short-circuit order preserved.
a="    check(s.a.qualified&&geometry(s.a.fit)&&s.b!=null)"
b=mark("SYNTHETIC_A_QUALIFIED")
# A failed qualifier reason is a constant code from the original predicate, not a score.
qcodes=("A_NOT_SIGNIFICANT","A_NOT_WEIGHTED","A_COVERAGE_FAIL","A_SDE_FAIL","A_PERIOD_FAIL",
        "A_EPOCH_FAIL","A_DURATION_FAIL","A_QUALIFIER_MISMATCH")
labels.extend(qcodes)
b+="""    if(!s.a.qualified) {
        val z=s.a.fit;val w=s.a.window
        diagnosticStage=when {
            !z.isSignificant -> DiagnosticStage.A_NOT_SIGNIFICANT
            z.weightingMode!="WEIGHTED_FLUX_ERR" -> DiagnosticStage.A_NOT_WEIGHTED
            !HunterResiduals.coveragePass(1,z.distinctTransitEpochsCount) -> DiagnosticStage.A_COVERAGE_FAIL
            !z.sde.isFinite()||z.sde<HunterResiduals.minimumSde(1) -> DiagnosticStage.A_SDE_FAIL
            !z.bestPeriodDays.isFinite()||z.bestPeriodDays !in w.minimum..w.maximum -> DiagnosticStage.A_PERIOD_FAIL
            !z.bestEpochBtjd.isFinite() -> DiagnosticStage.A_EPOCH_FAIL
            !z.transitDurationHours.isFinite()||z.transitDurationHours<=0||z.transitDurationHours>=6*z.bestPeriodDays -> DiagnosticStage.A_DURATION_FAIL
            else -> DiagnosticStage.A_QUALIFIER_MISMATCH
        }
    }
    check(s.a.qualified)
"""
b+=mark("SYNTHETIC_A_GEOMETRY")+"    check(geometry(s.a.fit))\n"
b+=mark("SYNTHETIC_B_NONNULL")+"    check(s.b!=null)"
replace(a,b)
insert("    val c=requireNotNull(s.c)","SYNTHETIC_C_NONNULL")
a="    check(c.allSelectedSectorsFit&&c.phases.map{it.phase}==listOf(0.0,.125,.25,.5,.75))"
b=mark("SYNTHETIC_C_COMPLETE")+"    check(c.allSelectedSectorsFit)\n"+mark("SYNTHETIC_PHASES_EXPECTED")+"    check(c.phases.map{it.phase}==listOf(0.0,.125,.25,.5,.75))"
replace(a,b)
insert("    check(c.phases.all{ph->ph.signedDepth?.let{it.depth.isFinite()&&","SYNTHETIC_PRIMARY_PHASE_FINITE")
insert("    check(c.phases.drop(1).all{ph->ph.primaryMinusControl?.let{it.depth.isFinite()&&","SYNTHETIC_CONTROL_PHASE_FINITE")
insert("    checkNotNull(c.pooledCycles)","SYNTHETIC_POOLED_CYCLES_NONNULL")
# Remove the complete original real-data entry point. Keep exact fixture and helpers unchanged.
i=s.index("fun main(args:Array<String>){")
assert s[i:].startswith('fun main(args:Array<String>){\n    if(args.contentEquals(arrayOf("synthetic")))') 
s=s[:i]+"""
fun main(args:Array<String>) {
    if(!args.contentEquals(arrayOf("synthetic"))) {
        println("SYNTHETIC_DIAGNOSTIC_FAILURE; STAGE=INVALID_MODE; CLASS=INVALID_ARGUMENT")
        kotlin.system.exitProcess(1)
    }
    try {
        synthetic()
        println("SYNTHETIC_DIAGNOSTIC_PASS; NO_FITS_NO_SCIENCE_EXECUTION")
    } catch (x:Throwable) {
        val kind=when(x) {
            is IllegalStateException -> "ILLEGAL_STATE"
            is IllegalArgumentException -> "ILLEGAL_ARGUMENT"
            is NullPointerException -> "NULL_POINTER"
            is ArithmeticException -> "ARITHMETIC"
            is AssertionError -> "ASSERTION"
            is OutOfMemoryError -> "OUT_OF_MEMORY"
            else -> "OTHER"
        }
        // No raw exception message, stack trace, value, target/path or photometry.
        println("SYNTHETIC_DIAGNOSTIC_FAILURE; STAGE="+diagnosticStage.name+"; CLASS="+kind)
        kotlin.system.exitProcess(1)
    }
}
"""
# Insert declaration after original imports. Only this constant enum/state is new.
declaration="private enum class DiagnosticStage { START, "+", ".join(labels)+" }\nprivate var diagnosticStage=DiagnosticStage.START\n"
replace("import kotlin.math.*\n","import kotlin.math.*\n\n"+declaration)
pathlib.Path(sys.argv[2]).write_text(s,encoding="utf-8")
# Strict label allowlist for shell/CI; no values or untrusted strings.
pathlib.Path(sys.argv[3]).write_text("\n".join(["INVALID_MODE","START"]+labels)+"\n",encoding="utf-8")

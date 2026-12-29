package experimental.hunter.replay

import kotlin.math.ln

/**
 * Numerical reduction after external verification. The supplied event manifest,
 * eligibility and disjointness evidence must come from an independent verifier.
 * This module performs no label inference, file access or deployment action.
 */
internal object Terminal {
    enum class State { MEASURED, POLICY_COMPLETE, STRUCTURAL_ABSENCE, UNAVAILABLE }
    data class Source(val key:String, val block:String, val products:Set<String>) {
        fun valid()=key.isNotBlank() && block.isNotBlank() && products.isNotEmpty() &&
            products.all { it.isNotBlank() }
    }
    data class Expected(val key:String, val lane:String, val input:String, val permitted:Set<State>)
    data class Observation(val key:String, val lane:String, val input:String,
                           val state:State, val score:Double?, val receipt:String)
    data class UnitTrace(val source:Source, val policy:String, val complete:Boolean,
                         val plan:List<Expected>, val events:List<Observation>)
    data class Reference(val source:Source, val score:Double)
    data class Result(val score:Double?,val bottom:Boolean,val ties:List<String>,val reason:String)
    private fun unavailable(reason:String)=Result(null,false,emptyList(),reason)
    private fun finite(s:Double?)=s!=null && s>=0 && s.isFinite()
    private fun disjoint(sources:Collection<Source>):Boolean {
        val keys=hashSetOf<String>();val blocks=hashSetOf<String>();val products=hashSetOf<String>()
        return sources.all { s -> s.valid() && keys.add(s.key) && blocks.add(s.block) && s.products.all(products::add) }
    }
    fun rank(trace:UnitTrace, frozenPolicy:String, training:Map<String,List<Reference>>):Result {
        if(!trace.complete || !trace.source.valid() || frozenPolicy.isBlank() || trace.policy!=frozenPolicy)
            return unavailable("UNVERIFIED_TRACE")
        val plan=trace.plan.associateBy { it.key }
        val events=trace.events.groupBy { it.key }
        if(plan.isEmpty() || plan.size!=trace.plan.size || plan.keys!=events.keys) return unavailable("INCOMPLETE_PLAN")
        val refs=training.values.flatten().map { it.source }.distinct()
        if(!disjoint(refs+trace.source))return unavailable("DEVELOPMENT_LEAKAGE")
        val scored=mutableMapOf<String,Double>()
        for((id,expected) in plan) {
            val e=events.getValue(id).distinct().singleOrNull()?:return unavailable("CONFLICTING_RETRY")
            if(id.isBlank() || e.lane.isBlank() || e.input.isBlank() || e.lane!=expected.lane ||
                e.input!=expected.input || e.receipt.isBlank() || e.state !in expected.permitted ||
                e.state==State.UNAVAILABLE) return unavailable("UNVERIFIED_EVENT")
            if(e.state!=State.MEASURED) {
                if(e.score!=null)return unavailable("NON_SCORE_EVENT")
                continue
            }
            if(!finite(e.score))return unavailable("INVALID_SCORE")
            val samples=training[e.lane]?:return unavailable("MISSING_TAIL")
            if(samples.isEmpty() || samples.map{it.source.key}.distinct().size!=samples.size ||
                samples.any{!finite(it.score)})return unavailable("INVALID_TAIL")
            val u=(1.0+samples.count{it.score>=e.score!!})/(samples.size+1.0)
            scored[id]=if(u==1.0)0.0 else -ln(u)
        }
        if(scored.isEmpty())return if(trace.events.any{it.state==State.STRUCTURAL_ABSENCE})
            Result(null,true,emptyList(),"VERIFIED_ABSENCE") else unavailable("NO_TERMINAL_EVIDENCE")
        val t=scored.values.max()
        return Result(t,false,scored.filterValues{it==t}.keys.sorted(),"COMPLETE_CONDITIONAL_RANK")
    }

    private fun values(data:List<Demonstration>)=data.map {
        require(it.nullTruth && it.independent)
        val t=it.terminal
        // The frozen protocol requires a finite complete-family maximum in every slot.
        // Retain absence in rank() as a distinct diagnostic, never as -infinity.
        require(!t.bottom && t.reason=="COMPLETE_CONDITIONAL_RANK" && finite(t.score))
        require(t.ties.isNotEmpty() && t.ties.all{it.isNotBlank()} && t.ties.size==t.ties.distinct().size)
        t.score!!
    }

    /** Test arithmetic only, no real roster is embedded or accepted by the CLI. */
    data class Demonstration(val source:Source,val terminal:Result,val nullTruth:Boolean,val independent:Boolean)
    fun boundary(data:List<Demonstration>,development:Set<Source>):Double {
        require(data.size==10000 && disjoint(data.map{it.source}+development))
        val values=values(data)
        return values.sortedDescending()[69]
    }

    /** Exercise only the frozen arithmetic on completed demonstrations. The supplied flags
     * cannot establish astronomical truth. No protected roster or release mechanism. */
    data class Counts(val threshold:Double,val ties:Int,val above:Int,val withinCountLimit:Boolean)
    fun countFixture(calibration:List<Demonstration>,validation:List<Demonstration>,
                     development:Set<Source>):Counts {
        val fixed=boundary(calibration,development)
        require(validation.size==12000)
        require(disjoint(validation.map{it.source}+calibration.map{it.source}+development))
        val values=values(validation)
        val above=values.count{it>fixed}
        return Counts(fixed,values.count{it==fixed},above,above<=98)
    }
}

fun main() {
    with(Terminal) {
        fun src(i:Int)=Terminal.Source("fixture-$i","block-$i",setOf("file-$i"))
        val truth=Terminal.State.MEASURED
        val expected=listOf("standard","jni","fixed","coherent","residual").mapIndexed { i,k->
            Terminal.Expected("v$i",k,"input$i",setOf(truth))
        }
        val events=expected.mapIndexed { i,x->Terminal.Observation(x.key,x.lane,x.input,truth,
            listOf(2.0,9.0,1.0,9.0,0.0)[i],"receipt$i") }
        val trace=Terminal.UnitTrace(src(0),"test",true,expected,events)
        val maps=expected.associate { x-> x.lane to (1..4).map { Terminal.Reference(src(it),it.toDouble()) } }
        fun run(t:Terminal.UnitTrace)=rank(t,"test",maps)
        val result=run(trace)
        check(result.ties==listOf("v1","v3") && result.score== -ln(1.0/5.0))
        check(run(trace.copy(events=events.reversed()+events[0]))==result)
        check(run(trace.copy(events=events.drop(1))).score==null)
        check(run(trace.copy(events=events+events[0].copy(score=4.0))).score==null)
        check(run(trace.copy(source=src(3))).score==null)
        check(run(trace.copy(source=src(0).copy(block=src(1).block))).score==null)
        check(run(trace.copy(source=src(0).copy(products=src(4).products))).score==null)
        check(run(trace.copy(complete=false)).score==null)
        check(rank(trace,"test",emptyMap()).score==null)
        val data=(10..10009).map{Terminal.Demonstration(src(it),result.copy(score=it.toDouble()),true,true)}
        val cutoff=boundary(data,setOf(src(1)))
        check(cutoff==9940.0 && data.count{it.terminal.score!!>cutoff}==69)
        for(bad in listOf(data.drop(1),data.drop(1)+data[1],data.drop(1)+data.first().copy(nullTruth=false),
                data.drop(1)+data.first().copy(independent=false))) {
            check(runCatching{boundary(bad,setOf(src(1)))}.isFailure)
        }
        val absent=Terminal.Result(null,true,emptyList(),"VERIFIED_ABSENCE")
        for(bad in listOf(absent,result.copy(score=Double.NaN),result.copy(ties=emptyList()),
                result.copy(score=Double.POSITIVE_INFINITY),result.copy(ties=listOf("x","x")))) {
            check(runCatching{boundary(data.drop(1)+data.first().copy(terminal=bad),setOf(src(1)))}.isFailure)
        }
        val dev=setOf(src(1))
        val valid=(0 until 12000).map { i ->
            Terminal.Demonstration(src(20000+i),result.copy(score=when{
                i<98->cutoff+1.0
                i<101->cutoff
                else->cutoff-1.0
            }),true,true)
        }
        fun evaluate(v:List<Terminal.Demonstration>)=countFixture(data,v,dev)
        check(evaluate(valid)==Terminal.Counts(cutoff,3,98,true))
        check(evaluate(valid.dropLast(1)+valid.last().copy(terminal=result.copy(score=cutoff+1.0)))==
            Terminal.Counts(cutoff,3,99,false))
        val head=valid.first()
        for(bad in listOf(head.copy(source=data.first().source),head.copy(source=dev.first()),
                head.copy(source=head.source.copy(block=data.last().source.block)),
                head.copy(source=head.source.copy(products=dev.first().products)),
                head.copy(terminal=absent),head.copy(nullTruth=false),head.copy(independent=false),valid.last())) {
            check(runCatching{evaluate(valid.drop(1)+bad)}.isFailure)
        }
        check(runCatching{evaluate(valid.drop(1))}.isFailure)
        println("SYNTHETIC_ONLY 12000 constructed values strict=98 ties=3 vs strict=99 ties=3, incomplete and leakage rejected")
        println("SYNTHETIC_ONLY 5 lanes 2 winners 10000 constructed values cutoff=9940 strict=69 no empirical estimate")
    }
}

// Append to the shared, pinned public parser and detrending prefix using long.sh.
private data class EndFit(val p:Double,val t:Double,val h:Double,val depth:Double,val gain:Double,
    val index:Int,val finite:Int)
private fun fitClock(train:List<List<RawFitsCadence>>,p0:Double,t0:Double,h:Double,
                     lo:Double,hi:Double,n:Int):EndFit {
    val step=(ln(hi)-ln(lo))/(n-1)
    val d=h/24
    check(p0 in lo..hi && t0.isFinite() && d>0 && 3*d<p0*exp(-2*step))
    val total=train.map { rows->rows.sumOf { val e=checkNotNull(it.fluxError);(1/e)/e } }
    val mean=train.mapIndexed { i,rows->rows.sumOf { val e=checkNotNull(it.fluxError);(it.detrendedFlux/e)/e }/total[i] }
    var winner:EndFit?=null
    var evaluated=0
    for(i in 0..128){
        val period=p0*exp((i-64)*step/32)
        if(period<lo||period>hi)continue
        val score=DoubleArray(17)
        val info=DoubleArray(17)
        val shift=DoubleArray(17){(it-8)*d/8}
        for((j,rows) in train.withIndex()){
            val weight=DoubleArray(17)
            val signal=DoubleArray(17)
            for(row in rows){
                val dt=row.btjd-t0
                val phase=dt-period*round(dt/period)
                if(abs(phase)>1.5*d)continue
                val sigma=checkNotNull(row.fluxError)
                val w=(1/sigma)/sigma
                val loss=w*(mean[j]-row.detrendedFlux)
                for(k in 0..16){
                    if(abs(phase-shift[k])<=d/2){
                        weight[k]+=w
                        signal[k]+=loss
                    }
                }
            }
            for(k in 0..16) {
                info[k]+=weight[k]*(1-weight[k]/total[j])
                score[k]+=signal[k]
            }
        }
        for(k in 0..16){
            if(info[k]<=0)continue
            val gain=max(0.0,score[k]).let{it*it/info[k]}
            check(gain.isFinite())
            evaluated++
            if(winner==null||gain>winner.gain)winner=EndFit(period,t0+shift[k],h,
                max(0.0,score[k])/info[k],gain,i*17+k,0)
        }
    }
    return checkNotNull(winner).copy(finite=evaluated)
}
fun main(args:Array<String>){
    val base=File(args.single())
    val groups=File("research/hunter-science-d3fd/public.txt").readLines().map{it.split(" ")}
        .groupBy{it[0].toLong()}.filterValues{it.size>=3}.toSortedMap().entries.toList()
    val fixed=org.json.JSONObject(File("research/hunter-science-d3fd/MULTI.json").readText()).getJSONArray("cases")
    val pins=(0 until fixed.length()).map{fixed.getJSONObject(it)}.associate{it.getString("id") to it.getString("sha256")}
    val out=File(base,"long")
    check(out.mkdir() && groups.size==7 && groups.count{it.value.size>3}==3)
    for((j,group) in groups.withIndex()){
        if(group.value.size<=3)continue
        val tic=group.key
        val clocks=group.value.dropLast(1).map(::readCurve)
        P=1.83+.173*j
        val truth=clocks.first().times.first()+P*((.137+.211*j)%1.0)
        for(depth in listOf(0,50,100,150,250)){
            val name="$tic-$depth-two"
            val bytes=File(base,"multi/$name.json").readBytes()
            check(pins[name]==HunterResumableTransport.sha(bytes))
            val old=org.json.JSONObject(bytes.toString(Charsets.UTF_8))
            val grid=old.getJSONObject("grid")
            val k=old.getJSONObject("diagnostics").getJSONObject("K")
            val train=clocks.map{rows(it,truth,depth)}
            val ra=train.flatten()
            check(ra.zipWithNext().all {it.first.btjd<it.second.btjd})
            val fit=fitClock(train,k.getDouble("p"),k.getDouble("t"),k.getDouble("h"),
                grid.getDouble("minimum"),grid.getDouble("maximum"),grid.getInt("gridPoints"))
            val seal=json.toJson(fit).toByteArray()
            FileOutputStream(File(out,"$name.fit")).use{ it.write(seal);it.fd.sync() }
            val rb=rows(readCurve(group.value.last()),truth,depth)
            check(ra.last().btjd<rb.first().btjd)
            val period=fit.p;val t=fit.t;val h=fit.h
            val pred=predictSector(rb,t,period,h,fit.depth)
            fun veto(data:List<RawFitsCadence>):Boolean{
                val r=engine.computeOddEvenAndSecondary(data,period,t,h)
                return PlanetHunterPolicy.passesVeto(r.oddEvenSigmaDiff,r.secondarySnr)
            }
            val outcome=linkedMapOf("case" to name,"sha256" to HunterResumableTransport.sha(seal),
                "A" to train.map{it.size},"B" to pred,"repeat" to HunterResiduals.passesRepeat(1,pred),
                "vetoA" to veto(ra),"vetoB" to veto(rb))
            File(out,"$name.json").writeText(json.toJson(outcome))
            println("SEALED_AND_TESTED "+name)
        }
    }
}

// Append to the readCurve prefix of Pairs.kt. No Android app or WorkManager mocks here.
fun main(args:Array<String>){
    val tic=388104525L
    val lib=File(args[2]).canonicalFile
    AstropyBls.bindResearchHostLibrary(File(args[0]).canonicalFile,args[1])
    check(HunterResumableTransport.sha(lib.readBytes())==args[3])
    System.load(lib.absolutePath)
    check(HunterResumableTransport.sha(lib.readBytes())==args[3])
    val json=GsonBuilder().serializeNulls().disableHtmlEscaping().create()
    fun emit(name:String,value:Any)=println("ART_"+name+" "+json.toJson(value))
    val pair=File("public.txt").readLines().map{it.split(" ")}
    check(pair.map{it[1]}==listOf("2","4") && pair.all{it[0]==tic.toString()})
    val data=pair.map{readCurve(it)}
    var (a,b)=data.map{engine.detrendLightCurve(it.times,it.flux,it.error,true,true)}
    check(a.last().btjd<b.first().btjd)
    for(pass in 1..2){
        val w=checkNotNull(HunterResiduals.periodWindow(a.last().btjd-a.first().btjd,b.last().btjd-b.first().btjd,pass))
        val fit=checkNotNull(engine.scanBoxLeastSquares(a,w.minimum,w.maximum,w.gridPoints,
            adaptiveRegions=true,collectShadowRegions=true))
        val box=checkNotNull(fit.diagnosticBox)
        val p=box.periodDays
        val t=box.epochBtjd
        val h=box.durationHours
        val trial=fit.periodogram.map{it.periodDays}.distinct()
        emit("BOX",listOf(pass,a.size,b.size,w,fit.weightingMode,fit.uncensoredSde,fit.maximumSignalResidue,box))
        val input=checkNotNull(AstropyBls.prepare(a))
        val packed=Circular.data(a)
        check(trial.size==12)
        for(q in trial)emit("NATIVE",listOf(pass,q,
            checkNotNull(input.legacyRawWordsForStatusParityV1(q)).map(Double::fromBits),
            checkNotNull(Circular.match(packed,q))))
        if(pass==2)break
        val recheck=predictSector(b,t,p,h,box.depthPpm/1e6)
        emit("HOLDOUT",listOf(recheck.status,recheck.covered,recheck.supported,recheck.control,
            HunterResiduals.passesRepeat(pass,recheck)))
        val local=HunterEphemeris(tic,p,t,h)
        val events=File("dv.txt").readLines().map{line->
            val (period,epoch,hours)=line.split(' ').map{it.toDouble()}
            HunterEphemeris(tic,period,epoch,hours)
        }
        check(events.size==38)
        val times=(a+b).map{it.btjd}
        val matches=events.mapNotNull{e->HunterTceMatcher.compare(local,e,times.first(),times.last())?.let{it to e}}
        emit("ARCHIVE",listOf(events.size,matches.size,matches.count{(m,e)->
            HunterTceMatcher.hasPairedCoverage(m,local,e,times.asSequence())}))
        for(i in 0..1){
            val sector=pair[i][1].toInt()
            val r=engine.computeOddEvenAndSecondary(if(i==0)a else b,p,t,h)
            emit("VETO",listOf(sector,r.oddEvenSigmaDiff,r.secondarySnr,
                PlanetHunterPolicy.passesVeto(r.oddEvenSigmaDiff,r.secondarySnr)))
            val x=data[i]
            emit("HARMONIC",checkNotNull(HunterFixedBoxHarmonicReview.fit(x.times,x.flux,x.error,p,t,h/24)))
            val tp=File(pair[i][3].replace("_lc.fits","_tp.fits"))
            check(HunterResumableTransport.sha(tp.readBytes())==pair[i][4])
            emit("TPF",java.io.DataInputStream(tp.inputStream().buffered()).use{
                TessPixelAudit.read(it,tic.toString(),sector,t,p,h){} })
        }
        a=HunterResiduals.apply(a,listOf(local)).also{check(HunterResiduals.usable(it,a.size))}
        b=HunterResiduals.apply(b,listOf(local)).also{check(HunterResiduals.usable(it,b.size))}
    }
    println("ART_COMPLETE")
}

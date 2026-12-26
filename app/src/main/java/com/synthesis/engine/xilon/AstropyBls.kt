package com.synthesis.engine.xilon

/** Direct Astropy 8.0.3 fast likelihood backend, conditional on Hunter trial periods.
 * No global significance or independent discovery follows from reusing A. */
internal object AstropyBls {
    @Volatile private var researchAbiSha256: String? = null
    private val loadedState = lazy {
        synchronized(this) {
            researchAbiSha256 != null ||
                try { System.loadLibrary("astropy_bls"); true } catch (_: UnsatisfiedLinkError) { false }
        }
    }
    private val loaded: Boolean get() = loadedState.value

    /** Experimental host only. Bind the exact loader input before any legacy
     * backend initialization. Never fall back to another binary on failure. */
    @Synchronized internal fun bindResearchHostLibrary(file: java.io.File, expectedSha256: String) {
        require(expectedSha256.matches(Regex("[0-9a-f]{64}")) &&
            !loadedState.isInitialized() && researchAbiSha256 == null)
        require(file.isAbsolute && file.canonicalFile == file.absoluteFile &&
            java.nio.file.Files.isRegularFile(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS))
        fun digest(): String {
            val sha = java.security.MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered(16384).use { input ->
                val data = ByteArray(16384)
                while (true) {
                    val n = input.read(data)
                    if (n < 0) break
                    require(n > 0)
                    sha.update(data, 0, n)
                }
            }
            return sha.digest().joinToString("") { "%02x".format(it) }
        }
        require(digest() == expectedSha256)
        System.load(file.absolutePath)
        check(digest() == expectedSha256)
        researchAbiSha256 = expectedSha256
    }
    internal fun boundResearchHostAbiSha256(): String? = researchAbiSha256
    private external fun power(data: DoubleArray, period: Double): DoubleArray?
    // Research host status ABI. The deployed Android library intentionally
    // has no such symbol; old fit() and its caller policy remain unchanged.
    private external fun powerStatusV1(data: DoubleArray, period: Double): DoubleArray?
    data class StatusCounts(val opportunities:Long,val noInformation:Long,
        val nonrepresentable:Long,val finiteInformation:Long,val brightOnly:Long,
        val eligibleDip:Long,val exactZeroDip:Long)
    data class FixedRankStatus(val status:String,val counts:StatusCounts?,
        val rawScore:Double?,val observedMaximum:Double?,val legacyFit:Fit?,val legacyRawWords:List<Long>?) {
        val scope:String get()="RESEARCH_SOURCE_EQUIVALENT_NATIVE_FIXED_TRIAL_STATUS_V1"
    }
    data class Fit(val period: Double, val epoch: Double, val depth: Double,
        val error: Double, val durationDays: Double, val likelihood: Double, val snr: Double)

    /** One prepared discovery-only series, reusable for checkpointed trial ranks.
     * Held-out flux must never enter this object. */
    class Prepared internal constructor(private val data: DoubleArray, private val origin: Double) {
        /** Exact prepared-input identity, including absolute time origin. */
        internal fun researchInputSha256V2(check:()->Unit):String {
            val md=java.security.MessageDigest.getInstance("SHA-256")
            val word=java.nio.ByteBuffer.allocate(8)
            fun append(value:Long){ word.clear();word.putLong(value);md.update(word.array()) }
            append(origin.toRawBits());append(data.size.toLong())
            for(i in data.indices){if(i%1024==0)check();append(data[i].toRawBits())}
            check()
            return md.digest().joinToString(""){"%02x".format(it)}
        }
        // Bounded research parity only; no worker caller.
        fun legacyRawWordsForStatusParityV1(period:Double):List<Long>? =
            power(data,period)?.map{it.toRawBits()}

        /** Actual instrumented vendor loop, not an inferred status from fit().
         * No score for unmeasured/no eligible/incomplete/nonrepresentable cases. */
        fun measureFixedRankStatusV1(period:Double,check:()->Unit={}):FixedRankStatus {
            fun unavailable(status:String)=FixedRankStatus(status,null,null,null,null,null)
            check()
            if(!period.isFinite()||period<=0)return unavailable("INVALID_PERIOD")
            val v=try{powerStatusV1(data,period)}
                catch(_:UnsatisfiedLinkError){return unavailable("UNAVAILABLE_NATIVE_STATUS_ABI")}
                ?:return unavailable("UNAVAILABLE_NATIVE_STATUS_RESULT")
            check()
            if(v.size!=15)return unavailable("INVALID_NATIVE_STATUS_LAYOUT")
            if(v[0]!=0.0)return unavailable(if(v[0]==1.0)"INVALID_NATIVE_INPUT"
                else if(v[0]==2.0)"NATIVE_KERNEL_FAILED" else "INVALID_NATIVE_STATUS_CODE")
            // Integrity-only bound from one fixed-period vendor loop:
            // ceil(P / (P/256/10)) <= 2561 including floating rounding,
            // plus 10 padding and one inclusive endpoint, for 25 durations.
            // Not a limit on observations or on the search family.
            val maximumOpportunities=25L*(2561L+10L+1L)
            fun count(i:Int):Long?=v[i].takeIf{it.isFinite()&&it>=0.0&&it<=maximumOpportunities.toDouble()&&
                it==it.toLong().toDouble()}?.toLong()
            val c=List(7){count(it+1)?:return unavailable("INVALID_NATIVE_STATUS_COUNTS")}
            val counts=StatusCounts(c[0],c[1],c[2],c[3],c[4],c[5],c[6])
            if(counts.opportunities !in 1L..maximumOpportunities||counts.noInformation+counts.nonrepresentable+counts.finiteInformation!=counts.opportunities||
                counts.brightOnly+counts.eligibleDip!=counts.finiteInformation||counts.exactZeroDip>counts.eligibleDip)
                return unavailable("INVALID_NATIVE_STATUS_PARTITION")
            val x=v.copyOfRange(8,15)
            val observed=x[0].takeIf{it.isFinite()&&it>=0.0}
            val t=origin+x[4]
            val legacy=if(x.all{it.isFinite()}&&t.isFinite()&&x[1]>0&&x[2]>0&&x[3]>0&&x[3]<period)
                Fit(period,t,x[1],x[2],x[3],x[6],x[5]) else null
            val status=when{
                counts.nonrepresentable>0->"NONREPRESENTABLE_WINDOW_SCORE_UNAVAILABLE"
                counts.finiteInformation==0L->"NO_ESTIMABLE_WINDOW"
                counts.eligibleDip==0L->"NO_DIP_ELIGIBLE_WINDOW"
                observed==null||x.any{!it.isFinite()}||x[6].toRawBits()!=observed.toRawBits()->
                    "INCONSISTENT_NATIVE_MAXIMUM"
                observed==0.0&&counts.exactZeroDip>0L->"MEASURED_FINITE_ZERO"
                observed>0.0&&legacy!=null->"MEASURED_FINITE_POSITIVE"
                else->"INCONSISTENT_NATIVE_MAXIMUM"
            }
            return FixedRankStatus(status,counts,
                observed.takeIf{status=="MEASURED_FINITE_ZERO"||status=="MEASURED_FINITE_POSITIVE"},observed,legacy,
                x.takeIf{it.all{value->value.isFinite()}}?.map{it.toRawBits()})
        }

        // Research observer receives the returned words of this exact legacy
        // invocation, even if its geometry is subsequently rejected. The
        // legacy JNI bridge itself may return null (including nonfinite words).
        fun fit(period: Double, check: () -> Unit = {}): Fit? =
            fitObserved(period, check, null)

        internal fun fitObserved(period: Double, check: () -> Unit,
                observeRawWords: ((List<Long>?) -> Unit)?): Fit? {
            check()
            if (!period.isFinite() || period <= 0) return null
            val v = power(data, period)
            observeRawWords?.invoke(v?.let{java.util.Collections.unmodifiableList(it.map(Double::toRawBits))})
            if(v==null)return null
            check()
            val t = origin + v[4]
            if (!t.isFinite() || v[1] <= 0 || v[2] <= 0 || v[3] <= 0 || v[3] >= period) return null
            return Fit(period,t,v[1],v[2],v[3],v[6],v[5])
        }
    }

    fun prepare(rows: List<RawFitsCadence>, check: () -> Unit = {}): Prepared? {
        if (!loaded || rows.size < 2 || rows.size > Int.MAX_VALUE/3) return null
        val n = rows.size
        val origin = rows.minOf { it.btjd }
        if (!origin.isFinite()) return null
        val flux = DoubleArray(n) { rows[it].detrendedFlux }
        flux.sort()
        val median = if (n%2 == 1) flux[n/2] else (flux[n/2-1] + flux[n/2])/2
        if (!median.isFinite()) return null
        val data = DoubleArray(3*n)
        rows.forEachIndexed { i,r ->
            if (i%1024 == 0) check()
            val dy = r.fluxError ?: return null
            if (!dy.isFinite() || dy <= 0) return null
            data[i] = r.btjd-origin
            data[i+n] = r.detrendedFlux-median
            data[i+2*n] = 1.0/(dy*dy)
            if (!data[i].isFinite() || !data[i+n].isFinite() ||
                !data[i+2*n].isFinite() || data[i+2*n] <= 0) return null
        }
        check()
        return Prepared(data,origin)
    }

    fun evaluate(rows: List<RawFitsCadence>, periods: List<Double>, check: () -> Unit = {}): List<Fit> {
        if (periods.isEmpty()) return emptyList()
        val prepared = prepare(rows,check) ?: return emptyList()
        return periods.distinct().mapNotNull { prepared.fit(it,check) }
    }
}

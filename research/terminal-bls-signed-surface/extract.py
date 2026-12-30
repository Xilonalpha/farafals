from pathlib import Path
p=Path(__file__).parent;s=(p/'Engine.original.kt').read_text()
a=s.index('        val t0Ref = cadences.first().btjd',s.index('    internal fun scanBoxLeastSquares('));b=s.index('        // SYN-076:',a)
prep=s[a:b];import re
prep=re.sub(r'return BlsOutput\([^\n]*\)', 'error("INVALID_REPLAY_INPUT")',prep)
a=s.index('        for (pIdx in start until stop)',b);b=s.index('            if (spectrum == null) srValues[pIdx]',a)
loop=s[a:b]
needle='            var periodArithmeticInvalid = false'
loop=loop.replace(needle,needle+'\n            var positive=0;var negative=0;var zero=0;var negMaximum=0.0;var posMaximum=0.0')
needle='''                                if (finite) periodFiniteWindows++ else periodNonrepresentableWindows++'''
assert loop.count(needle)==1;loop=loop.replace(needle,needle+'''
                                if(finite) {
                                    if(sSum<0){positive++;posMaximum=maxOf(posMaximum,statistic)}
                                    else if(sSum>0){negative++;negMaximum=maxOf(negMaximum,statistic)}
                                    else zero++
                                }''')
header='''package com.synthesis.engine.xilon
import kotlin.math.*
internal fun replay(cadences:List<RawFitsCadence>,minPeriodDays:Double,maxPeriodDays:Double,nPeriods:Int,nBins:Int,maxWidthBins:Int,
    accept:(Int,Double,Double,Int,Int,Boolean,Int,Int,Int,Double,Double)->Unit) {
    val n=cadences.size
'''
tail='''
        check(fluxes.maxOrNull()!!-fluxes.minOrNull()!!>1e-9)
        for(i in 0 until n)centered[i]*=weights[i]
        val logStep=(ln(maxPeriodDays)-ln(minPeriodDays))/(nPeriods-1)
        val binWeightSum=DoubleArray(nBins);val binWeightedFluxSum=DoubleArray(nBins);val binCount=IntArray(nBins)
        fun periodAt(index:Int):Double=when(index){0->maxPeriodDays;nPeriods-1->minPeriodDays;else->maxPeriodDays*kotlin.math.exp(-index*logStep)}
        val start=0;val stop=nPeriods;val minWidthBins=1
        val fixedTrialOnly=false;val recordWindowCounts=true
        var fixedEstimableWindows=0;var fixedNonrepresentableWindows=0
        fun checkActive(){}
'''
end='''            accept(pIdx,period,periodBestSr,periodFiniteWindows,periodNonrepresentableWindows,periodArithmeticInvalid,positive,negative,zero,posMaximum,negMaximum)
        }
}
'''
(p/'ExactLoop.kt').write_text(header+prep+tail+loop+end)

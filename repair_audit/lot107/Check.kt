package com.synthesis.engine.xilon
fun main() {
    var count = 0
    for (column in listOf(null,"SAP_FLUX","PDCSAP_FLUX","KSPSAP_FLUX","UNKNOWN"))
        for (verified in listOf(false,true))
            for (depth in listOf(Double.NaN,Double.POSITIVE_INFINITY,-1.0,0.0,100.0,999999.0,1e6))
                for (ratio in listOf(Double.NaN,Double.POSITIVE_INFINITY,-1.0,0.0,0.1,1.0,Double.MAX_VALUE)) {
                    val expected = column == "SAP_FLUX" && verified && depth.isFinite() && depth > 0 && depth < 1e6 && ratio.isFinite() && ratio >= 0 && (depth*(1+ratio)).isFinite()
                    val result = estimateSapDilutionDepth(depth,ratio,column,verified)
                    check((result != null) == expected)
                    if (result != null) check(result == depth*(1+ratio))
                    count++
                }
    println("$count policy cases passed")
}

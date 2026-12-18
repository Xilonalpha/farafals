"""Generate a standalone JVM harness directly from the production Kotlin source."""
from pathlib import Path
src=Path('app/src/main/java/com/synthesis/engine/xilon/TessFitsLightCurveEngine.kt').read_text()
def take(a,b):
    start=src.index(a)
    return src[start:src.index(b,start)]
Path('Bench.kt').write_text('import java.nio.*\nimport kotlin.math.*\n'+
    take('data class RawFitsCadence','data class RealFitsBlsResult')+'class Engine {\n'+
    take('    private data class FitsColumnDef','    private data class MastProductRef')+
    take('    internal data class ParsedFitsTable','    internal data class OddEvenSecondaryStats')+
    '}\n'+take('internal fun supportedEpochs','data class SectorCheck')+"""
fun main(args:Array<String>) {
 val engine=Engine()
 val option = args.firstOrNull()?.takeIf { it.startsWith("--") }
 val mode = option?.substringBefore("=")
 val seed = if(mode == "--block-control") option!!.substringAfter("=", "20261218").toInt() else 20261218
 require(mode == null || mode == "--sign-control" || mode == "--block-control")
 for (file in if(mode != null) args.drop(1) else args.toList()) {
    val f=java.io.File(file)
    val table=engine.parseTessFitsLightCurve(f.readBytes())
    if(table==null){println(f.name+" INVALID");continue}
    val rows=engine.detrendLightCurve(table.times,table.fluxes,table.fluxErrors)
    if(rows.size < 2 || !rows.first().btjd.isFinite() || !rows.last().btjd.isFinite() ||
       (rows.last().btjd-rows.first().btjd)*0.9 <= 0.5) {
        println(f.name+" INVALID");continue
    }
    val searchRows = when(mode) {
        "--sign-control" -> rows.map { it.copy(detrendedFlux = -it.detrendedFlux) }
        "--block-control" -> {
            val rng = kotlin.random.Random(seed xor f.name.hashCode())
            val signs = mutableMapOf<Long, Double>()
            rows.map { row ->
                val block = floor((row.btjd-rows.first().btjd)*2.0).toLong()
                val sign = signs.getOrPut(block) { if(rng.nextBoolean()) 1.0 else -1.0 }
                // The production series is flux/median - 1. Preserve each absolute residual.
                row.copy(detrendedFlux = sign * row.detrendedFlux)
            }
        }
        else -> rows
    }
    if (mode != null) {
        check(rows.size == searchRows.size)
        check(rows.indices.all { i ->
            val a = rows[i]
            val b = searchRows[i]
            a.btjd == b.btjd && a.fluxError == b.fluxError &&
                abs(a.detrendedFlux) == abs(b.detrendedFlux)
        }) { "Control changed absolute residuals, times or errors" }
    }
    val b=engine.runBoxLeastSquares(searchRows,0.5,min(30.0,(rows.last().btjd-rows.first().btjd)*0.9))
    println(listOf(f.name,table.headerTicId,table.sector,table.nativeCadenceSeconds,table.times.size,b.bestPeriodDays,b.sde,b.detectionStatus,b.distinctTransitEpochsCount).joinToString(" "))
 }
}
""")

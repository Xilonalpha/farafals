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
 val control = args.firstOrNull() == "--sign-control"
 for (file in if(control) args.drop(1) else args.toList()) {
    val f=java.io.File(file)
    val table=engine.parseTessFitsLightCurve(f.readBytes())
    if(table==null){println(f.name+" INVALID");continue}
    val rows=engine.detrendLightCurve(table.times,table.fluxes,table.fluxErrors)
    if(rows.size < 2 || !rows.first().btjd.isFinite() || !rows.last().btjd.isFinite() ||
       (rows.last().btjd-rows.first().btjd)*0.9 <= 0.5) {
        println(f.name+" INVALID");continue
    }
    val searchRows = if(control) rows.map { it.copy(detrendedFlux = 2.0-it.detrendedFlux) } else rows
    val b=engine.runBoxLeastSquares(searchRows,0.5,min(30.0,(rows.last().btjd-rows.first().btjd)*0.9))
    println(listOf(f.name,table.headerTicId,table.sector,table.nativeCadenceSeconds,table.times.size,b.bestPeriodDays,b.sde,b.detectionStatus,b.distinctTransitEpochsCount).joinToString(" "))
 }
}
""")

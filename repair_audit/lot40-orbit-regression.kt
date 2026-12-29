internal data class SchematicOrbitLayout(
    val rPrimaryPx: Float,
    val rCompanionPx: Float,
    val hzInnerPx: Float,
    val hzOuterPx: Float,
    val drawHzRing: Boolean
)

internal fun computeSchematicOrbitLayout(
    primaryA: Double,
    companionA: Double,
    companionTeqK: Double,
    maxRadiusPx: Float
): SchematicOrbitLayout {
    require(maxRadiusPx.isFinite() && maxRadiusPx > 0f)
    val safeMaxR = maxRadiusPx
    require(primaryA.isFinite() && primaryA > 0.0 && companionA.isFinite() && companionA > 0.0)
    val safePrimaryA = primaryA
    val safeCompanionA = companionA
    val safeTeq = companionTeqK.takeIf { it.isFinite() && it > 10.0 } ?: 0.0
    val hzInnerAu = safeCompanionA * (safeTeq / 310.0) * (safeTeq / 310.0)
    val hzOuterAu = safeCompanionA * (safeTeq / 195.0) * (safeTeq / 195.0)
    val refMaxA = maxOf(safePrimaryA, safeCompanionA)
    val showHzRing = safeTeq > 0.0 && hzInnerAu.isFinite() && hzOuterAu.isFinite() && hzInnerAu <= refMaxA * 3.5

    val maxAu = maxOf(refMaxA, if (showHzRing) hzOuterAu else 0.0)
    val scale = safeMaxR / 1.2

    val rPrimaryPx = (safePrimaryA / maxAu * scale).toFloat()
    val rCompanionPx = (safeCompanionA / maxAu * scale).toFloat()

    val rawInnerPx = if (showHzRing) (hzInnerAu / maxAu * scale).toFloat() else 0f
    val rawOuterPx = if (showHzRing) (hzOuterAu / maxAu * scale).toFloat() else 0f
    val canDrawHz = showHzRing && hzOuterAu > hzInnerAu && rawInnerPx < safeMaxR - 2f && rawOuterPx > rawInnerPx + 2f

    return SchematicOrbitLayout(
        rPrimaryPx = rPrimaryPx,
        rCompanionPx = rCompanionPx,
        hzInnerPx = rawInnerPx.coerceAtMost(safeMaxR),
        hzOuterPx = rawOuterPx.coerceAtMost(safeMaxR),
        drawHzRing = canDrawHz
    )
}

fun main() {
 val a=computeSchematicOrbitLayout(0.05,0.1,260.0,18f)
 check(kotlin.math.abs(a.rCompanionPx/a.rPrimaryPx-2f)<1e-5f)
 check(a.rCompanionPx<=18f)
 val b=computeSchematicOrbitLayout(0.1,0.1,260.0,100f)
 check(b.rPrimaryPx==b.rCompanionPx)
 val c=computeSchematicOrbitLayout(0.02,0.5,1400.0,120f)
 check(c.hzOuterPx<=120f && c.rCompanionPx<=120f)
 check(runCatching { computeSchematicOrbitLayout(Double.NaN,0.1,260.0,100f) }.isFailure)
 check(!computeSchematicOrbitLayout(0.1,0.2,Double.NaN,100f).drawHzRing)
 println("6/6 PASS")
}

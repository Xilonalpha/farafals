package com.synthesis.engine.xilon

import kotlin.math.exp
import org.junit.Assert.*
import org.junit.Test

class HunterCorrelatedTransitDiagnosticTest {
    private val a = HunterJointTransitDiagnostic.FixedTransit(.81,.25,.10)
    private val b = HunterJointTransitDiagnostic.FixedTransit(1.62,.26,.08)
    private val dt = 120.0 / 86400.0
    private val noise = HunterCorrelatedTransitDiagnostic.Noise(.0004,.02)

    @Test fun fixedPhaseEvidenceIsSignedConditionalAndDoesNotMoveEphemeris() {
        val t = HunterJointTransitDiagnostic.FixedTransit(1.0,.25,.08)
        val rows=(0..5000).map { i -> val time=i*dt
            RawFitsCadence(time,1.0, .003+.002*time-.002*t.exposureProfile(time,dt), .001) }
        val result=requireNotNull(HunterCorrelatedTransitDiagnostic.fixedPhaseSensitivity(rows,1.0,.25,.08*24,dt))
        assertEquals(12,result.size)
        assertTrue(result.filter { it.phase==0.0 }.all { it.coveredWindows>0 &&
            kotlin.math.abs(it.fit!!.secondaryDepth-.002)<1e-10 && it.fit.secondaryConditionalError>0 })
        assertTrue(result.filter { it.phase!=0.0 }.all { kotlin.math.abs(it.fit!!.secondaryDepth)<1e-10 })
        assertNull(HunterCorrelatedTransitDiagnostic.fixedPhaseSensitivity(rows.map { it.copy(fluxError=null) },1.0,.25,.08*24,dt))
    }

    @Test fun noTrendSubtractionLosesAnEmbeddedTemplate() {
        val rows = (0..10000).asSequence().map {
            val t = it * dt
            HunterJointTransitDiagnostic.Sample(t, .003+.002*t -
                .02*a.exposureProfile(t,dt) - 75e-6*b.exposureProfile(t,dt), 1e6)
        }
        val fit = requireNotNull(HunterCorrelatedTransitDiagnostic.fit(rows,a,b,dt,noise))
        assertEquals(.02,fit.primaryDepth,1e-12)
        assertEquals(75e-6,fit.secondaryDepth,1e-12)
        assertEquals(.002,fit.baselineSlopePerDay,1e-12)
        assertEquals(.003,fit.baseline,1e-12)
        assertNull(HunterCorrelatedTransitDiagnostic.fit(rows,a,a,dt,noise))
    }

    @Test fun irregularGapsMatchDenseCovarianceReference() {
        val rows = (0..100).map {
            val t = it * .037 + if (it > 55) .53 else 0.0
            HunterJointTransitDiagnostic.Sample(t, .003+.0004*t -
                .001*a.exposureProfile(t,dt) - 75e-6*b.exposureProfile(t,dt) +
                .0001*kotlin.math.sin(it * .58),1e8*(1+it%4))
        }
        val v = Array(rows.size) { i -> DoubleArray(rows.size) { j ->
            noise.amplitude*noise.amplitude*exp(-kotlin.math.abs(rows[i].time-rows[j].time)/noise.correlationDays) +
                if (i == j) 1.0/rows[i].weight else 0.0
        } }
        val inv = Array(rows.size) { DoubleArray(rows.size) }
        for (i in v.indices) inv[i][i] = 1.0
        eliminate(v,inv)
        val x = rows.map { doubleArrayOf(1.0,it.time,-a.exposureProfile(it.time,dt),-b.exposureProfile(it.time,dt)) }
        val gram = Array(4) { DoubleArray(4) }; val rhs = Array(4) { DoubleArray(5) }
        for (m in 0..3) {
            for (n in 0..3) gram[m][n] = rows.indices.sumOf { i ->
                rows.indices.sumOf { j -> x[i][m] * inv[i][j] * x[j][n] }
            }
            rhs[m][0] = rows.indices.sumOf { i ->
                rows.indices.sumOf { j -> x[i][m] * inv[i][j] * rows[j].relativeFlux }
            }
            rhs[m][m+1] = 1.0
        }
        eliminate(gram,rhs)
        val fit = requireNotNull(HunterCorrelatedTransitDiagnostic.fit(rows.asSequence(),a,b,dt,noise))
        assertEquals(rhs[2][0],fit.primaryDepth,1e-10)
        assertEquals(rhs[3][0],fit.secondaryDepth,1e-10)
        assertEquals(kotlin.math.sqrt(rhs[3][4]),fit.secondaryConditionalError,1e-10)
        assertEquals(kotlin.math.sqrt(rhs[2][3]),fit.primaryConditionalError,1e-10)
        assertEquals(kotlin.math.sqrt(rhs[2][3]+rhs[3][4]-2*rhs[2][4]),fit.depthDifferenceConditionalError,1e-10)
    }

    @Test fun jointOverlappingControlsMatchDenseCovarianceAndSignedContrasts() {
        val phases=listOf(0.0,.125,.25,.5,.75)
        val templates=phases.map { HunterJointTransitDiagnostic.FixedTransit(.81,.25+.81*it,.16) }
        val depths=listOf(75e-6,-30e-6,40e-6,.0001,10e-6)
        val rows=(0..180).map { i ->
            val t=i*.027+if(i>95).31 else 0.0
            RawFitsCadence(t,1.0,.003+.0004*t-templates.indices.sumOf {
                depths[it]*templates[it].exposureProfile(t,dt)
            } + .00008*kotlin.math.sin(i*.48),.0001*(1+i%3))
        }
        val covariance=Array(rows.size){i->DoubleArray(rows.size){j->
            noise.amplitude*noise.amplitude*exp(-kotlin.math.abs(rows[i].btjd-rows[j].btjd)/noise.correlationDays)+
                if(i==j) rows[i].fluxError!!*rows[i].fluxError!! else 0.0
        }}
        val lower=Array(rows.size){DoubleArray(rows.size)}
        for(i in rows.indices) for(j in 0..i){
            var v=covariance[i][j]
            for(k in 0 until j)v-=lower[i][k]*lower[j][k]
            lower[i][j]=if(i==j)kotlin.math.sqrt(v) else v/lower[j][j]
        }
        val inv=Array(rows.size){i->DoubleArray(rows.size){j->if(i==j)1.0 else 0.0}}
        eliminate(covariance,inv)
        val x=rows.map{r->doubleArrayOf(1.0,r.btjd)+templates.map{-it.exposureProfile(r.btjd,dt)}.toDoubleArray()}
        val ncol=7
        val gram=Array(ncol){DoubleArray(ncol)}
        val rhs=Array(ncol){DoubleArray(ncol+1)}
        for(m in 0 until ncol) {
            for(n in 0 until ncol) gram[m][n]=rows.indices.sumOf{i->
                rows.indices.sumOf{j->x[i][m]*inv[i][j]*x[j][n]}}
            rhs[m][0]=rows.indices.sumOf{i->rows.indices.sumOf{j->x[i][m]*inv[i][j]*rows[j].detrendedFlux}}
            rhs[m][m+1]=1.0
        }
        eliminate(gram,rhs)
        val fit=requireNotNull(HunterCorrelatedTransitDiagnostic.fitFixedJointPhases(rows,.81,.25,.16,dt,noise))
        assertEquals(rows.size.toLong(),fit.rows)
        for(j in phases.indices){
            val p=fit.phases[j];val k=j+2
            assertEquals(phases[j],p.phase,0.0)
            assertEquals(rhs[k][0],p.signedDepth,1e-10)
            assertEquals(kotlin.math.sqrt(rhs[k][k+1]),p.conditionalError,1e-10)
            assertTrue(p.coveredWindows>0)
            if(j==0){assertNull(p.primaryMinusControlDepth);assertNull(p.differenceConditionalError)}
            else {
                assertEquals(rhs[2][0]-rhs[k][0],p.primaryMinusControlDepth!!,1e-10)
                assertEquals(kotlin.math.sqrt(rhs[2][3]+rhs[k][k+1]-2*rhs[2][k+1]),p.differenceConditionalError!!,1e-10)
            }
        }
        // Independent dense Cholesky whitening of the very same covariance.
        val whitened=rows.indices.map{i->x[i]+rows[i].detrendedFlux}.toTypedArray()
        for(i in rows.indices) for(j in 0..ncol){
            for(k in 0 until i)whitened[i][j]-=lower[i][k]*whitened[k][j]
            whitened[i][j]/=lower[i][i]
        }
        val variance=rhs[2][3]
        // The target-specific planning information must be exactly the
        // nuisance-profiled inverse variance from the independent dense oracle.
        val reference=75e-6
        val detectability=HunterHeldoutStack.detectability(HunterHeldoutStack.CoherentReview(
            "TEST_ONLY",listOf(HunterHeldoutStack.SectorJointEvidence(2,fit)),true,emptyList()), reference,
            HunterHeldoutStack.ObservationGoal(kotlin.math.sqrt(variance)/2))
        assertEquals(1/variance,detectability.actualWithinSectorConditionalInformation!!,1e-3)
        assertEquals(reference/kotlin.math.sqrt(variance),detectability.conservativeExpectedConditionalScore!!,1e-10)
        assertEquals(3.0,detectability.requirement.equivalentAdditionalCurrentInformationBlocks!!,1e-10)
        val w=DoubleArray(ncol){rhs[it][3]/variance}
        val norm=1/kotlin.math.sqrt(variance)
        val g=whitened.map{z->w.indices.sumOf{w[it]*z[it]}}
        val residual=whitened.map{z->z[ncol]-rhs.indices.sumOf{rhs[it][0]*z[it]}}
        val groups=rows.indices.groupBy{kotlin.math.round((rows[it].btjd-.25)/.81).toLong()}
        val block=requireNotNull(fit.cycleConsistency)
        assertEquals(1/variance,block.primaryInformation,1e-3)
        assertEquals(rhs[2][0]*norm,block.conditionalPrimaryScore,1e-9)
        assertEquals(block.conditionalPrimaryScore,block.sumObservedScore,1e-9)
        assertEquals(1.0,block.cycles.sumOf{it.informationFraction},1e-11)
        assertEquals(groups.keys,block.cycles.map{it.cycle}.toSet())
        for(c in block.cycles){
            val indices=groups.getValue(c.cycle)
            val info=indices.sumOf{g[it]*g[it]}
            val wn=DoubleArray(ncol){m->indices.sumOf{g[it]*whitened[it][m]}}
            val cost=wn.indices.sumOf{i->wn.indices.sumOf{j->wn[i]*rhs[i][j+1]*wn[j]}}
            assertEquals(indices.size.toLong(),c.rows)
            assertEquals(info/(norm*norm),c.informationFraction,1e-11)
            assertEquals(indices.sumOf{g[it]*residual[it]}/norm,c.consistencyResidual,1e-9)
            assertEquals(kotlin.math.sqrt(kotlin.math.max(0.0,info-cost))/norm,c.conditionalResidualError!!,1e-10)
            assertEquals(info*rhs[2][0]/norm,c.expectedScore,1e-9)
            // Directly form normal equations from the retained *whitened*
            // rows; this is independent of subtracting the block statistics.
            val remaining=rows.indices.filter{it !in indices}
            val gg=Array(ncol){i->DoubleArray(ncol){j->
                remaining.sumOf{whitened[it][i]*whitened[it][j]}}}
            val bb=Array(ncol){i->DoubleArray(ncol+1){j->
                if(j==0)remaining.sumOf{whitened[it][i]*whitened[it][ncol]}
                else if(j==i+1)1.0 else 0.0}}
            eliminate(gg,bb)
            assertEquals(bb[2][0],c.leaveOneBlockDepth!!,1e-10)
            assertEquals(kotlin.math.sqrt(bb[2][3]),c.leaveOneBlockConditionalError!!,1e-10)
        }
        assertNull(HunterCorrelatedTransitDiagnostic.fitFixedJointPhases(rows.reversed(),.81,.25,.16,dt,noise))
        assertNull(HunterCorrelatedTransitDiagnostic.fitFixedJointPhases(rows.map{it.copy(fluxError=null)},.81,.25,.16,dt,noise))
    }

    private fun eliminate(a: Array<DoubleArray>, x: Array<DoubleArray>) {
        for (k in a.indices) {
            val pivot = a[k][k]
            assertTrue(pivot > 0.0 && pivot.isFinite())
            for (j in a[k].indices) a[k][j] /= pivot
            for (j in x[k].indices) x[k][j] /= pivot
            for (i in a.indices) if (i != k) {
                val f = a[i][k]
                for (j in a[i].indices) a[i][j] -= f*a[k][j]
                for (j in x[i].indices) x[i][j] -= f*x[k][j]
            }
        }
    }
}

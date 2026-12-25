package com.synthesis.engine.xilon

import com.synthesis.data.remote.api.MastPortalApi
import java.io.File
import java.lang.reflect.Proxy
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HunterBlsCheckpointTest {
    @get:Rule val temp = TemporaryFolder()

    private fun engine(): TessFitsLightCurveEngine {
        val api = Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
            arrayOf(MastPortalApi::class.java)) { _, _, _ -> error("offline") } as MastPortalApi
        return TessFitsLightCurveEngine(api, OkHttpClient())
    }

    @Test fun renewableComputeChunksYieldAtDurableWallBoundaryAndResumeExactSpectrum() {
        // Explicit synthetic numerical fixture, not an observed planet.
        val rows=List(96){i->
            val t=i*.143+(i%3)*.0004
            val f=if(i%9==0)-.018 else .0001*(i%7)
            RawFitsCadence(t,1+f,f,.0004+(i%5)*.00003)
        }
        val grid=617
        val e=engine()
        for(resolution in HunterBlsResolution.entries){
            val pointCost=rows.size.toLong()+resolution.phaseBins*resolution.maxWidthBins
            val limit=127*pointCost
            val key=HunterBlsCheckpoint.identity("renew-work-chunk",1,.6,8.0,grid,rows,resolution)
            val direct=File(temp.root,"${resolution.name}-direct.spectrum")
            val split=File(temp.root,"${resolution.name}-resumed.spectrum")
            val expected=HunterFileSpectrum(direct,key,grid,resolution=resolution).use{
                requireNotNull(e.scanBoxLeastSquares(rows,.6,8.0,grid,spectrum=it,resolution=resolution))
            }
            class WallDeadline:RuntimeException()
            val first=com.synthesis.service.worker.HunterExecutionPolicy.GridWorkChunks(limit)
            var expired=false
            HunterFileSpectrum(split,key,grid,resolution=resolution).use{spectrum->
                assertThrows(WallDeadline::class.java){
                    do{
                        val start=spectrum.count
                        val stop=checkNotNull(first.nextStop(start,grid,pointCost,expired))
                        var latest=start
                        val output=e.scanBoxLeastSquares(rows,.6,8.0,grid,stopExclusive=stop,
                            spectrum=spectrum,resolution=resolution,onCommit={count->
                                assertEquals(count,spectrum.count)
                                first.committed(latest,count,pointCost);latest=count
                                // Real worker yields at an actual durable commit,
                                // here inside the third chunk, not a budget stop.
                                if(count>=256){expired=true;throw WallDeadline()}
                            })
                        assertNull(output)
                        assertEquals(stop,spectrum.count)
                    }while(!expired)
                }
                assertEquals(256,spectrum.count)
                assertEquals(256*pointCost,first.attemptSpent)
                assertEquals(2L,first.renewals)
                assertNull(first.nextStop(spectrum.count,grid,pointCost,true))
            }
            val second=com.synthesis.service.worker.HunterExecutionPolicy.GridWorkChunks(limit)
            HunterFileSpectrum(split,key,grid,resolution=resolution).use{spectrum->
                assertEquals(256,spectrum.count)
                var output:TessFitsLightCurveEngine.BlsOutput?
                do{
                    val start=spectrum.count
                    val stop=checkNotNull(second.nextStop(start,grid,pointCost,false))
                    var latest=start
                    output=e.scanBoxLeastSquares(rows,.6,8.0,grid,stopExclusive=stop,
                        spectrum=spectrum,resolution=resolution,onCommit={count->
                            assertEquals(count,spectrum.count)
                            second.committed(latest,count,pointCost);latest=count
                        })
                    if(output==null)assertEquals(stop,spectrum.count)
                }while(output==null)
                assertEquals(grid,spectrum.count)
                assertEquals(expected,output)
                assertEquals((grid-256)*pointCost,second.attemptSpent)
            }
            assertArrayEquals(File(direct.path+".scores").readBytes(),File(split.path+".scores").readBytes())
            assertArrayEquals(direct.readBytes(),split.readBytes())
        }
    }

    @Test fun optimizedBlsRetainsEveryLegacyPeriodScoreAndFirstMaximum() {
        // Explicit arithmetic fixture, not an observed transit. Sparse bins,
        // wrapped boxes, exact-score ties, non-uniform errors and both grids.
        val rows = List(46) { i ->
            val t = (i + 1) * .787 + (i % 3) * .0001
            val f = if (i % 8 == 0) -.02 else if (i % 2 == 0) .00005 else -.00005
            RawFitsCadence(t, 1 + f, f, .0003 + (i % 7) * .0001)
        }
        val count = 67
        val minimum = .6
        val maximum = 12.0
        val times = DoubleArray(rows.size) { rows[it].btjd - rows.first().btjd }
        val weights = DoubleArray(rows.size) { 1.0 / (rows[it].fluxError!! * rows[it].fluxError!!) }
        val total = weights.sum()
        val mean = rows.indices.sumOf { weights[it] * rows[it].detrendedFlux } / total
        val centered = DoubleArray(rows.size) { rows[it].detrendedFlux - mean }

        for (resolution in HunterBlsResolution.entries) {
            val bins = resolution.phaseBins
            val grid = DoubleArray(count)
            var winning = TessFitsLightCurveEngine.BlsPeak(-1, 0.0, 0, 1, 0.0)
            val logStep = (kotlin.math.ln(maximum) - kotlin.math.ln(minimum)) / (count - 1)
            for (p in 0 until count) {
                val period = when (p) {
                    0 -> maximum
                    count - 1 -> minimum
                    else -> maximum * kotlin.math.exp(-p * logStep)
                }
                val frequency = 1.0 / period
                val binWeight = DoubleArray(bins)
                val binFlux = DoubleArray(bins)
                val binCount = IntArray(bins)
                for (i in rows.indices) {
                    val phase = (times[i] * frequency) % 1.0
                    val k = ((if (phase < 0.0) phase + 1.0 else phase) * bins).toInt().coerceIn(0, bins - 1)
                    binWeight[k] += weights[i]
                    binFlux[k] += weights[i] * centered[i]
                    binCount[k]++
                }
                var best = TessFitsLightCurveEngine.BlsPeak(p, 0.0, 0, 1, 0.0)
                for (start in 0 until bins) {
                    var sum = 0.0
                    var weight = 0.0
                    var points = 0
                    for (width in 1..resolution.maxWidthBins) {
                        val k = (start + width - 1) % bins
                        sum += binFlux[k]
                        weight += binWeight[k]
                        points += binCount[k]
                        if (points < 4 || points >= rows.size - 4 || sum >= 0.0) continue
                        val r = weight / total
                        if (r <= 1e-6 || r >= 1.0 - 1e-6) continue
                        val normal = sum / total
                        val score = kotlin.math.sqrt((normal * normal) / (r * (1.0 - r)))
                        if (score.isFinite() && score > best.score) {
                            val inMean = sum / weight
                            val outMean = -sum / (total - weight)
                            val ref = 1.0 + mean + outMean
                            val depth = (outMean - inMean) / ref
                            if (ref <= 0.0 || !depth.isFinite() || depth <= 0.0 || depth >= 1.0) continue
                            best = TessFitsLightCurveEngine.BlsPeak(p, score, start, width, depth)
                        }
                    }
                }
                grid[p] = best.score
                if (best.score > winning.score) winning = best
            }
            val key = HunterBlsCheckpoint.identity("exact-arithmetic-fixture", 1, minimum, maximum, count, rows, resolution)
            val manifest = File(temp.root, "${resolution.name}.exact")
            HunterFileSpectrum(manifest, key, count, resolution = resolution).use { spectrum ->
                assertNotNull(engine().scanBoxLeastSquares(rows, minimum, maximum, count, spectrum = spectrum,
                    resolution = resolution))
                val actual = mutableListOf<Long>()
                spectrum.replay { actual += it.toRawBits() }
                assertEquals(grid.map { it.toRawBits() }, actual)
                assertEquals(winning, spectrum.peak)
            }
        }
    }

    @Test fun halfCellReviewHasNestedGridAndIndependentCheckpointIdentity() {
        val standard = requireNotNull(HunterResiduals.periodWindow(26.0, 27.0, 1))
        val review = requireNotNull(HunterResiduals.halfCellReviewWindow(standard, 26.0))
        val resolution = HunterBlsResolution.HALF_CELL_REVIEW
        assertEquals(2 * (standard.gridPoints - 1) + 1, review.gridPoints)
        assertEquals(standard.minimum, review.minimum, 0.0)
        assertEquals(standard.maximum, review.maximum, 0.0)
        assertTrue(review.gridDriftDays < standard.gridDriftDays)
        assertEquals(25.0 / 256, resolution.maxWidthBins.toDouble() / resolution.phaseBins, 0.0)
        val rows = List(480) { i ->
            val t = i * .027 + (i % 3) * .001
            val f = if (kotlin.math.abs(Math.IEEEremainder(t - .13, 1.87)) < .018) -.009 else 0.0001 * (i % 7)
            RawFitsCadence(t, 1 + f, f, .001)
        }
        val grid = 83
        val e = engine()
        val key = HunterBlsCheckpoint.identity("synthetic-control", 1, .6, 8.0, grid, rows,
            resolution = resolution)
        val standardKey = HunterBlsCheckpoint.identity("synthetic-control", 1, .6, 8.0, grid, rows)
        assertFalse(key.contentEquals(standardKey))
        val manifest = File(temp.root, "review.spectrum")
        val expected = requireNotNull(e.scanBoxLeastSquares(rows, .6, 8.0, grid, resolution = resolution))
        HunterFileSpectrum(manifest, key, grid, resolution = resolution).use {
            assertNull(e.scanBoxLeastSquares(rows, .6, 8.0, grid, stopExclusive = 43, spectrum = it,
                resolution = resolution))
            assertEquals(43, it.count)
        }
        HunterFileSpectrum(manifest, key, grid, resolution = resolution).use {
            assertEquals(43, it.count)
            assertEquals(expected, e.scanBoxLeastSquares(rows, .6, 8.0, grid, spectrum = it,
                resolution = resolution))
        }
        HunterFileSpectrum(manifest, standardKey, grid).use { assertEquals(0, it.count) }
        val standardOutput = e.runBoxLeastSquares(rows, .6, 8.0, grid)
        assertEquals(standardOutput, e.scanBoxLeastSquares(rows, .6, 8.0, grid,
            resolution = HunterBlsResolution.STANDARD))
    }

    @Test fun fileSpectrumResumesPastFormerCapWithoutTruncatingGlobalStatistics() {
        // Explicit synthetic control: validates numerical coverage, not an observed planet.
        val rows = List(48) { i ->
            val t = i * .29 + i % 3 * .013
            val flux = if (i % 7 == 0) -.012 else (i % 5) * .0001
            RawFitsCadence(t, flux + 1, flux, .0005)
        }
        val grid = 65_540
        val e = engine()
        val key = HunterBlsCheckpoint.identity("synthetic-control", 1, .6, 8.0, grid, rows)
        val manifest = File(temp.root, "wide.spectrum")
        HunterFileSpectrum(manifest, key, grid).use { spectrum ->
            assertNull(e.scanBoxLeastSquares(rows, .6, 8.0, grid, stopExclusive = 65_535, spectrum = spectrum))
            assertEquals(65_535, spectrum.count)
            spectrum.append(.1234)  // Simulate an interrupted transaction with a tail on disk below.
        }
        File(manifest.path + ".scores").appendBytes(ByteArray(8) { 0x7f })
        HunterFileSpectrum(manifest, key, grid).use { spectrum ->
            assertEquals(65_535, spectrum.count)
            val fit = requireNotNull(e.scanBoxLeastSquares(rows, .6, 8.0, grid, spectrum = spectrum))
            assertEquals(grid, spectrum.count)
            val values = ArrayList<Double>()
            spectrum.replay { values += it }
            assertEquals(grid, values.size)
            val mean = values.average()
            val sd = kotlin.math.sqrt(values.map { (it - mean) * (it - mean) }.average())
            val best = requireNotNull(values.maxOrNull())
            assertEquals(best, requireNotNull(fit.maximumSignalResidue), 0.0)
            assertEquals(if (sd > 1e-12 && best > mean) (best - mean) / sd else 0.0,
                requireNotNull(fit.uncensoredSde), 0.0)
            assertEquals(values.sortedDescending().take(12), fit.periodogram.map { it.signalResidue })
        }
        val scoreFile = File(manifest.path + ".scores")
        java.io.RandomAccessFile(scoreFile, "rw").use { out ->
            val b = out.read()
            out.seek(0)
            out.write(b xor 1)
        }
        HunterFileSpectrum(manifest, key, grid).use { assertEquals(0, it.count) }
    }

    @Test fun fileSpectrumMatchesUninterruptedBlsOnRealFits() {
        val e = engine()
        val fixture = listOf(".", "..").map { File(it, "repair_audit/lot101/sector3.fits") }.first { it.isFile }
        val t = requireNotNull(e.parseTessFitsLightCurve(fixture.readBytes()))
        val rows = e.detrendLightCurve(t.times, t.fluxes, t.fluxErrors)
        val grid = 617
        val key = HunterBlsCheckpoint.identity("real-tic-150428135-sector-3", 1, .6, 18.0, grid, rows)
        val manifest = File(temp.root, "real.spectrum")
        for (end in listOf(17, 253, 513)) {
            HunterFileSpectrum(manifest, key, grid).use { spectrum ->
                assertNull(e.scanBoxLeastSquares(rows, .6, 18.0, grid, stopExclusive = end, spectrum = spectrum))
                assertEquals(end, spectrum.count)
            }
        }
        HunterFileSpectrum(manifest, key, grid).use {
            val retained = requireNotNull(e.scanBoxLeastSquares(rows, .6, 18.0, grid, spectrum = it, collectShadowRegions = true))
            val direct = requireNotNull(e.scanBoxLeastSquares(rows, .6, 18.0, grid, collectShadowRegions = true))
            assertTrue(direct.shadowRegionTrials.isNotEmpty())
            assertEquals(direct, retained)
            assertEquals(e.runBoxLeastSquares(rows, .6, 18.0, grid), retained.copy(shadowRegionTrials = emptyList()))
        }
    }

    @Test fun interruptionImmediatelyAfterDurableGridCommitRestoresExactFitsCoverage() {
        val e=engine()
        val fixture=listOf(".", "..").map { File(it,"repair_audit/lot101/sector3.fits") }.first { it.isFile }
        val table=requireNotNull(e.parseTessFitsLightCurve(fixture.readBytes()))
        val rows=e.detrendLightCurve(table.times,table.fluxes,table.fluxErrors)
        val grid=663
        val manifest=File(temp.root,"slice.spectrum")
        val key=HunterBlsCheckpoint.identity("TIC 150428135 SPOC sector 3",1,.6,18.0,grid,rows)
        val previous=mutableListOf<Int>()
        class SliceInterrupted:RuntimeException()
        HunterFileSpectrum(manifest,key,grid).use {
            assertThrows(SliceInterrupted::class.java) {
                e.scanBoxLeastSquares(rows,.6,18.0,grid,spectrum=it,onCommit={ count ->
                    previous += count
                    throw SliceInterrupted()
                })
            }
            assertTrue(it.count in 1 until grid)
            assertEquals(previous.single(),it.count)
        }
        HunterFileSpectrum(manifest,key,grid).use {
            assertEquals(previous.single(),it.count)
            assertEquals(e.runBoxLeastSquares(rows,.6,18.0,grid),
                e.scanBoxLeastSquares(rows,.6,18.0,grid,spectrum=it))
            assertEquals(grid,it.count)
        }
        val differentPlan=HunterBlsCheckpoint.identity("same TIC different holdout",1,.6,18.0,grid,rows)
        HunterFileSpectrum(manifest,differentPlan,grid).use { assertEquals(0,it.count) }
    }

    @Test fun checksumConsistentButScientificallyInvalidManifestRecomputes() {
        val key = ByteArray(32) { it.toByte() }
        val manifest = File(temp.root, "consistency.spectrum")
        val scoreFile = File(manifest.path + ".scores")
        val fixture = doubleArrayOf(0.125, 0.5, 0.5, 0.1)
        val valid = TessFitsLightCurveEngine.BlsPeak(1, 0.5, 8, 3, 0.019)
        HunterFileSpectrum(manifest,key,5).use { spectrum ->
            fixture.forEach(spectrum::append)
            spectrum.commit(fixture.size, valid)
        }
        val originalManifest = manifest.readBytes()
        val originalScores = scoreFile.readBytes()

        fun mutateManifest(update: java.nio.ByteBuffer.() -> Unit) {
            val payload = originalManifest.copyOf(76)
            java.nio.ByteBuffer.wrap(payload).update()
            // An internally inconsistent checkpoint can still carry valid storage checksums.
            manifest.writeBytes(payload + java.security.MessageDigest.getInstance("SHA-256").digest(payload))
        }

        for (mutation in listOf<java.nio.ByteBuffer.() -> Unit>(
            { putInt(40,2) }, // equally high but later grid index
            { putInt(40,0); putDouble(44,0.125) }, // self-consistent selected cell, not global max
            { putDouble(44,0.49) }, // score disagrees with indexed cell
            { putDouble(60,0.0) }, // impossible positive-power box
        )) {
            scoreFile.writeBytes(originalScores)
            mutateManifest(mutation)
            HunterFileSpectrum(manifest,key,5).use {
                assertEquals(0,it.count)
                assertEquals(-1,it.peak.index)
                assertEquals(0L,scoreFile.length())
            }
        }

        for (bad in listOf(Double.NaN, Double.POSITIVE_INFINITY, -0.5)) {
            val invalidScores = originalScores.copyOf()
            java.nio.ByteBuffer.wrap(invalidScores).putDouble(8 * 3,bad)
            scoreFile.writeBytes(invalidScores)
            val checksum = java.util.zip.CRC32().apply { update(invalidScores) }.value
            mutateManifest { putLong(68,checksum) }
            HunterFileSpectrum(manifest,key,5).use { assertEquals(0,it.count) }
        }

        scoreFile.writeBytes(originalScores)
        manifest.writeBytes(originalManifest)
        HunterFileSpectrum(manifest,key,5).use { spectrum ->
            assertEquals(valid,spectrum.peak)
            val restored = mutableListOf<Double>()
            spectrum.replay(restored::add)
            assertEquals(fixture.toList(),restored)
            spectrum.append(0.6)
            assertThrows(IllegalArgumentException::class.java) { spectrum.commit(5,valid) }
        }
        HunterFileSpectrum(manifest,key,5).use { assertEquals(4,it.count) }
    }

    @Test fun zeroSpectrumRequiresCanonicalEmptyWinnerAndCancellationKeepsCommittedPair() {
        val key = ByteArray(32)
        val manifest = File(temp.root,"cancel.spectrum")
        val scoreFile = File(manifest.path + ".scores")
        val count = 4_097  // more than one 16 KiB validation block
        val noPeak = TessFitsLightCurveEngine.BlsPeak(-1,0.0,0,1,0.0)
        HunterFileSpectrum(manifest,key,count).use { spectrum ->
            repeat(count) { spectrum.append(0.0) }
            assertThrows(IllegalArgumentException::class.java) {
                spectrum.commit(count,noPeak.copy(start=1))
            }
            spectrum.commit(count,noPeak)
        }
        val committedManifest = manifest.readBytes()
        val committedScores = scoreFile.readBytes()
        var activeChecks = 0
        assertThrows(kotlin.coroutines.cancellation.CancellationException::class.java) {
            HunterFileSpectrum(manifest,key,count) {
                if (++activeChecks == 3) throw kotlin.coroutines.cancellation.CancellationException()
            }.close()
        }
        assertArrayEquals(committedManifest,manifest.readBytes())
        assertArrayEquals(committedScores,scoreFile.readBytes())
        HunterFileSpectrum(manifest,key,count).use {
            assertEquals(noPeak,it.peak)
            assertEquals(count,it.count)
        }
    }

    @Test fun legacyPrefixCannotBeImportedWithInvalidFirstMaximumOrEmptySentinel() {
        val key = ByteArray(32)
        val file = File(temp.root,"legacy.bin")
        val manifest = File(temp.root,"migrated.spectrum")
        val scores = doubleArrayOf(0.3,0.5,0.5)
        val valid = TessFitsLightCurveEngine.BlsPrefix(3,scores,1,0,1,0.03)
        val wrongIndex = valid.copy(bestIndex=2)
        assertThrows(IllegalArgumentException::class.java) { HunterBlsCheckpoint(file).save(key,5,wrongIndex) }
        HunterFileSpectrum(manifest,key,5,wrongIndex).use { assertEquals(0,it.count) }
        val impossibleEmpty = TessFitsLightCurveEngine.BlsPrefix(3,DoubleArray(3),-1,4,1,0.0)
        assertThrows(IllegalArgumentException::class.java) { HunterBlsCheckpoint(file).save(key,5,impossibleEmpty) }
        HunterBlsCheckpoint(file).save(key,5,valid)
        HunterFileSpectrum(manifest,key,5,HunterBlsCheckpoint(file).load(key,5)).use {
            assertEquals(3,it.count)
            assertEquals(1,it.peak.index)
        }
    }

    @Test fun archivedFitsReplayIsExactlyEqualAcrossRestarts() {
        val api = Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
            arrayOf(MastPortalApi::class.java)) { _, _, _ -> error("offline") } as MastPortalApi
        val engine = TessFitsLightCurveEngine(api, OkHttpClient())
        val fixture = listOf(".", "..").map { File(it, "repair_audit/lot101/sector3.fits") }.first { it.isFile }
        val table = requireNotNull(engine.parseTessFitsLightCurve(fixture.readBytes()))
        val rows = engine.detrendLightCurve(table.times, table.fluxes, table.fluxErrors)
        val grid = 211
        val min = .6
        val max = 18.0
        val file = File(temp.root, "one.bin")
        val key = HunterBlsCheckpoint.identity("sector3", 1, min, max, grid, rows)
        var prefix: TessFitsLightCurveEngine.BlsPrefix? = null
        for (end in listOf(1, 63, 64, 129)) {
            val store = HunterBlsCheckpoint(file)
            val result = engine.scanBoxLeastSquares(rows, min, max, grid, prefix, end,
                { store.save(key, grid, it) })
            assertNull("Partial spectrum must never report a candidate", result)
            prefix = requireNotNull(HunterBlsCheckpoint(file).load(key, grid))
            assertEquals(end, prefix.count)
        }
        val resumed = requireNotNull(engine.scanBoxLeastSquares(rows, min, max, grid, prefix, grid,
            { HunterBlsCheckpoint(file).save(key, grid, it) }))
        val full = engine.runBoxLeastSquares(rows, min, max, grid)
        assertTrue(full.periodogram.isNotEmpty())
        assertEquals(full, resumed)
        val fullySaved = requireNotNull(HunterBlsCheckpoint(file).load(key, grid))
        assertEquals(grid, fullySaved.count)
        assertEquals(full, engine.scanBoxLeastSquares(rows, min, max, grid, fullySaved, grid))
        assertNull(HunterBlsCheckpoint(file).load(
            HunterBlsCheckpoint.identity("different product", 1, min, max, grid, rows), grid))
        assertNull(HunterBlsCheckpoint(file).load(key, grid + 1))
        file.writeBytes(file.readBytes().also { it[66] = (it[66].toInt() xor 1).toByte() })
        assertNull(HunterBlsCheckpoint(file).load(key, grid))
    }

    @Test fun completedOrderedSpectrumReadbackBindsActualScoresAndSurvivesResume() {
        val rows=List(96){ i ->
            val t=i*.143+(i%3)*.0004
            val f=if(i%9==0)-.018 else .0001*(i%7)
            RawFitsCadence(t,1+f,f,.0004+(i%5)*.00003)
        }
        val grid=2051 // Cross the production 16KiB streaming block boundary.
        val key=HunterBlsCheckpoint.identity("synthetic-ordered-score-readback",1,.6,8.0,grid,rows)
        val manifest=File(temp.root,"ordered-sealed.spectrum")
        val data=File(manifest.path+".scores")
        val e=engine()
        HunterFileSpectrum(manifest,key,grid).use { spectrum ->
            assertNull(e.scanBoxLeastSquares(rows,.6,8.0,grid,stopExclusive=31,spectrum=spectrum))
            assertEquals(31,spectrum.count)
            assertNull(spectrum.completedOrderEvidence())
        }
        val seal=HunterFileSpectrum(manifest,key,grid).use { spectrum ->
            val result=checkNotNull(e.scanBoxLeastSquares(rows,.6,8.0,grid,spectrum=spectrum))
            val proof=checkNotNull(spectrum.completedOrderEvidence())
            assertEquals(grid,proof.evaluatedOrdinals)
            assertEquals(checkNotNull(result.maximumSignalResidue),proof.rawMaximumSignalResidue,0.0)
            assertEquals(spectrum.peak.index,proof.firstMaximumOrdinal)
            proof
        }
        fun hash(bytes:ByteArray)=java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString(""){"%02x".format(it)}
        val words=data.readBytes() // Small synthetic fixture only; production streams.
        assertEquals(grid*8,words.size)
        assertEquals(hash(words),seal.spectrumBytesSha256)
        assertEquals(hash(manifest.readBytes()),seal.commitManifestSha256)
        val ordinalBytes=java.io.ByteArrayOutputStream()
        java.io.DataOutputStream(ordinalBytes).use { out ->
            out.write("HUNTER_BLS_ORDERED_ORDINAL_SCORE_V1\n".toByteArray(Charsets.UTF_8))
            out.write(key);out.writeInt(grid)
            java.io.DataInputStream(java.io.ByteArrayInputStream(words)).use { input ->
                repeat(grid){ ordinal->out.writeInt(ordinal);out.writeLong(input.readLong()) }
            }
        }
        assertEquals(hash(ordinalBytes.toByteArray()),seal.ordinalScoreSha256)
        HunterFileSpectrum(manifest,key,grid).use { spectrum ->
            assertEquals(seal,spectrum.completedOrderEvidence())
            var calls=0
            assertThrows(java.util.concurrent.CancellationException::class.java){
                spectrum.completedOrderEvidence{ if(++calls==2)throw java.util.concurrent.CancellationException() }
            }
            assertEquals(seal,spectrum.completedOrderEvidence())
            java.io.RandomAccessFile(data,"rw").use { file ->
                val byte=file.read();file.seek(0);file.write(byte xor 1)
            }
            assertThrows(java.io.IOException::class.java){spectrum.completedOrderEvidence()}
        }
        HunterFileSpectrum(manifest,key,grid).use { spectrum -> 
            assertEquals(0,spectrum.count)
            assertNull(spectrum.completedOrderEvidence())
        }
    }


    @Test fun orderedSpectrumReadbackDistinguishesTiesAllZeroAndChangedOrdinalOrder() {
        val key=ByteArray(32){it.toByte()}
        fun seal(name:String,values:List<Double>,k:ByteArray=key):HunterFileSpectrum.CompletedOrderEvidence {
            val file=File(temp.root,name)
            return HunterFileSpectrum(file,k,values.size).use { spectrum ->
                values.forEach(spectrum::append)
                val strongest=values.maxOrNull()!!
                val first=if(strongest>0)values.indexOf(strongest) else -1
                val peak=TessFitsLightCurveEngine.BlsPeak(first,strongest,0,1,if(first>=0).01 else 0.0)
                spectrum.commit(values.size,peak)
                checkNotNull(spectrum.completedOrderEvidence())
            }
        }
        val tied=seal("ties.spectrum",listOf(.01,.03,.03,.02))
        assertEquals(1,tied.firstMaximumOrdinal)
        val changedOrder=seal("changed-order.spectrum",listOf(.03,.01,.03,.02))
        assertNotEquals(tied.ordinalScoreSha256,changedOrder.ordinalScoreSha256)
        assertNotEquals(tied.spectrumBytesSha256,changedOrder.spectrumBytesSha256)
        val changedKey=seal("changed-key.spectrum",listOf(.01,.03,.03,.02),ByteArray(32){(it+1).toByte()})
        assertEquals(tied.spectrumBytesSha256,changedKey.spectrumBytesSha256)
        assertNotEquals(tied.ordinalScoreSha256,changedKey.ordinalScoreSha256)
        assertNotEquals(tied.commitManifestSha256,changedKey.commitManifestSha256)
        val changedGrid=seal("changed-grid.spectrum",listOf(.01,.03,.03,.02,0.0))
        assertNotEquals(tied.ordinalScoreSha256,changedGrid.ordinalScoreSha256)
        val zero=seal("zero.spectrum",listOf(0.0,0.0))
        assertEquals(-1,zero.firstMaximumOrdinal)
        assertEquals(0.0,zero.rawMaximumSignalResidue,0.0)
        val corrupt=File(temp.root,"ties.spectrum")
        HunterFileSpectrum(corrupt,key,4).use { spectrum ->
            java.io.RandomAccessFile(corrupt,"rw").use { file->file.seek(76);val old=file.read();file.seek(76);file.write(old xor 1) }
            assertThrows(java.io.IOException::class.java){spectrum.completedOrderEvidence()}
        }
        val suffix=File(temp.root,"changed-order.spectrum")
        HunterFileSpectrum(suffix,key,4).use { spectrum ->
            File(suffix.path+".scores").appendBytes(byteArrayOf(1))
            assertThrows(java.io.IOException::class.java){spectrum.completedOrderEvidence()}
        }
        val truncated=File(temp.root,"changed-grid.spectrum")
        HunterFileSpectrum(truncated,key,5).use { spectrum ->
            java.io.RandomAccessFile(File(truncated.path+".scores"),"rw").use{it.setLength(39)}
            assertThrows(java.io.IOException::class.java){spectrum.completedOrderEvidence()}
        }
    }


    @Test fun retainedRawGridResumesCopyAndVerifiesAfterTargetCheckpointCleanup() {
        val checkpoint=File(temp.root,"disposable").apply{mkdirs()}
        val custody=File(temp.root,"custody")
        val manifest=File(checkpoint,"score.spectrum")
        val key=ByteArray(32){(it*3).toByte()}
        val count=4101
        val names=listOf(.02,.04,.04,.01)
        val peak=TessFitsLightCurveEngine.BlsPeak(1,.04,0,1,.01)
        val seal=HunterFileSpectrum(manifest,key,count).use { spectrum ->
            repeat(count){spectrum.append(names[it%names.size])}
            spectrum.commit(count,peak)
            checkNotNull(spectrum.completedOrderEvidence())
        }
        val descriptor=HunterFileSpectrum.archiveDescriptor(seal)
        val exact=manifest.readBytes()+File(manifest.path+".scores").readBytes()
        assertEquals(108L+8L*count,descriptor.bytes)
        assertTrue(exact.size>16_384)
        var calls=0
        HunterFileSpectrum(manifest,key,count).use { spectrum ->
            assertThrows(java.util.concurrent.CancellationException::class.java){
                spectrum.archiveCompletedOrder(custody,seal,checkReadback={
                    if(++calls==4)throw java.util.concurrent.CancellationException()
                })
            }
        }
        val partial=custody.walkTopDown().single{it.name.endsWith(".part")}
        assertEquals(108L+16_384L,partial.length())
        assertFalse(custody.walkTopDown().any{it.name.endsWith(".bin")})
        // Partial damage must not be trusted on retry; authoritative original
        // source remains untouched, and the final full evidence is identical.
        java.io.RandomAccessFile(partial,"rw").use{r->r.seek(110);val b=r.read();r.seek(110);r.write(b xor 1)}
        HunterFileSpectrum(manifest,key,count).use { spectrum ->
            assertEquals(descriptor,spectrum.archiveCompletedOrder(custody,seal))
            assertEquals(descriptor,spectrum.archiveCompletedOrder(custody,seal,
                checkSpace={error("deduplicated content must not allocate another copy")}))
        }
        val archive=custody.walkTopDown().single{it.name.endsWith(".bin")}
        assertEquals(descriptor.identitySha256+".bin",archive.name)
        assertArrayEquals(exact,archive.readBytes())
        assertFalse(custody.walkTopDown().any{it.name.endsWith(".part")})
        assertTrue(checkpoint.deleteRecursively())
        assertEquals(descriptor,HunterFileSpectrum.verifyCompletedOrderArchive(
            custody,key,count,HunterBlsResolution.STANDARD,seal))
        assertThrows(java.io.IOException::class.java){
            HunterFileSpectrum.verifyCompletedOrderArchive(
                custody,ByteArray(32),count,HunterBlsResolution.STANDARD,seal)
        }
        java.io.RandomAccessFile(archive,"rw").use{r->r.seek(108+16_384L);val b=r.read();r.seek(108+16_384L);r.write(b xor 1)}
        assertThrows(java.io.IOException::class.java){
            HunterFileSpectrum.verifyCompletedOrderArchive(custody,key,count,HunterBlsResolution.STANDARD,seal)
        }
        assertTrue(archive.delete())
        assertThrows(java.io.IOException::class.java){
            HunterFileSpectrum.verifyCompletedOrderArchive(custody,key,count,HunterBlsResolution.STANDARD,seal)
        }
    }

    @Test fun retainedRawGridResourceFailureNeverPublishesAndZeroConventionSurvives() {
        val manifest=File(temp.root,"zero-retain.spectrum")
        val custody=File(temp.root,"zero-custody")
        val key=ByteArray(32)
        HunterFileSpectrum(manifest,key,3).use { spectrum ->
            repeat(3){spectrum.append(0.0)}
            spectrum.commit(3,TessFitsLightCurveEngine.BlsPeak(-1,0.0,0,1,0.0))
            val seal=checkNotNull(spectrum.completedOrderEvidence())
            assertThrows(java.io.IOException::class.java){
                spectrum.archiveCompletedOrder(custody,seal,checkSpace={remaining->
                    assertTrue(remaining>0);throw java.io.IOException("synthetic resource denial")
                })
            }
            assertFalse(custody.walkTopDown().any{it.name.endsWith(".bin")})
            assertEquals(seal,spectrum.completedOrderEvidence())
            val archive=spectrum.archiveCompletedOrder(custody,seal)
            assertEquals(archive,HunterFileSpectrum.verifyCompletedOrderArchive(
                custody,key,3,HunterBlsResolution.STANDARD,seal))
            assertEquals(-1,seal.firstMaximumOrdinal)
            assertEquals(0.0,seal.rawMaximumSignalResidue,0.0)
        }
    }
}

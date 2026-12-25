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

    @Test fun archivedRealFitsPairBindsActualOrderedGridCustodyAndReceiptAfterCleanup() {
        // Offline technical fixture, not an actual Android worker/cursor run,
        // blind planet success requirement, null control, or independent calibration.
        val receipts=com.synthesis.service.worker.HunterTargetOutcomeReceipt
        val e=engine()
        val tic=150428135L
        val campaign="INDEX_ROSTER"
        val pair="OFFLINE_TECHNICAL_S1_S3"
        val root=listOf(".","..").map{File(it,"repair_audit/lot101")}.first{it.isDirectory}
        val aFile=File(root,"sample.fits")
        val bFile=File(root,"sector3.fits")
        val aName="tess2018206045859-s0001-0000000150428135-0120-s_lc.fits"
        val bName="tess2018263035959-s0003-0000000150428135-0123-s_lc.fits"
        val aSha="4b2aa5d5584b4cc3f4e56eb6d39476ceb3d9176921d5074915f6dd70e189487e"
        val bSha="8fc37ca3d0e9f065f74505aaad536554b171627792f22bacb442e515603ed241"
        fun hash(bytes:ByteArray)=java.security.MessageDigest.getInstance("SHA-256")
            .digest(bytes).joinToString(""){"%02x".format(it)}
        fun fileHash(f:File):String {
            val md=java.security.MessageDigest.getInstance("SHA-256")
            f.inputStream().buffered().use { input ->
                val buf=ByteArray(16384)
                while(true){val n=input.read(buf);if(n<0)break;md.update(buf,0,n)}
            }
            return md.digest().joinToString(""){"%02x".format(it)}
        }
        fun read(file:File,name:String,sector:Int,lane:String,expectedSha:String,
                 expectedCount:Int,first:Double):Pair<List<RawFitsCadence>,org.json.JSONObject>{
            assertEquals(expectedSha,fileHash(file))
            val original=checkNotNull(e.parseTessFitsLightCurve(file))
            assertEquals(tic,checkNotNull(original.headerTicId?.trim()?.toLongOrNull()))
            assertEquals(sector,checkNotNull(original.sector))
            assertEquals(expectedCount,original.times.size)
            assertEquals(first,original.times.first(),1e-9)
            val table=checkNotNull(original.measuredRows())
            // Actual INDEX_ROSTER photometry route admits no invalid-error rows.
            assertEquals(original.times.size,table.times.size)
            assertEquals("PDCSAP_FLUX",table.fluxColumnName)
            assertEquals("FILTERED_QUALITY_ZERO",table.qualityFlagStatus)
            assertTrue(matchesTessCadence(table.nativeCadenceSeconds,120))
            assertTrue(table.times.size in 1200..50_000)
            assertTrue(checkNotNull(table.fluxErrors).all{it.isFinite()&&it>0})
            val rows=e.detrendLightCurve(table.times,table.fluxes,table.fluxErrors,
                preserveNativeSampling=false,hunterGroupedTrend=false)
            assertTrue(rows.size in 200..3800)
            assertTrue(rows.first().btjd<rows.last().btjd)
            val provenance=org.json.JSONObject().put("requestedArchiveMission","TESS")
                .put("requestedArchiveProductUrl","https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F"+name)
                .put("fitsMissionIdentityStatus",original.missionIdentityStatus)
                .put("missionCalibrationScope","TESS_ONLY_NOT_CROSS_MISSION_CALIBRATED")
                .put("headerNominalCadenceSeconds",table.nativeCadenceSeconds?:org.json.JSONObject.NULL)
                .put("fluxColumn",table.fluxColumnName).put("fluxUnit",table.fluxUnit?.name?:org.json.JSONObject.NULL)
                .put("timeScaleHeader",table.timeScaleHeader).put("qualityPolicy",table.qualityFlagStatus)
                .put("originalFluxUncertaintyStatus",original.fluxUncertaintyStatus)
                .put("admittedFluxUncertaintyStatus",table.fluxUncertaintyStatus).put("excludedErrorRows",0)
                .put("admittedRowsBeforeDetrend",table.times.size).put("retainedRowsAfterDetrend",rows.size)
                .put("samplingPolicy","LEGACY_TIME_GROUPED").put("trendPolicy","LEGACY_GROUPED_MEDIAN_V1")
                .put("cadenceIdentityEvidence",org.json.JSONObject()
                    .put("schema","HUNTER_CADENCE_IDENTITY_PRODUCER_DIGESTS_V1")
                    .put("scope","PARSER_SURVIVORS_MEASURED_ROWS_AND_RETAINED_TIME_ORDER_NOT_RAW_FITS_ROW_MASK")
                    .put("parserSurvivorCount",original.times.size)
                    .put("parserCadenceNumbersPresent",original.cadenceNumbers!=null)
                    .put("parserSurvivorOrderSha256",receipts.cadenceOrderSha256(original.times,original.cadenceNumbers))
                    .put("measuredAdmittedCount",table.times.size)
                    .put("measuredCadenceNumbersPresent",table.cadenceNumbers!=null)
                    .put("measuredAdmittedOrderSha256",receipts.cadenceOrderSha256(table.times,table.cadenceNumbers))
                    .put("retainedDetrendedCount",rows.size)
                    .put("retainedDetrendedTimeOrderSha256",receipts.cadenceOrderSha256(rows))
                    .put("originalFitsRowOrdinalPreimage",org.json.JSONObject.NULL)
                    .put("independentRawFitsVerificationStatus","UNAVAILABLE_ORIGINAL_FITS_NOT_RETAINED_BY_THIS_RECEIPT"))
            return rows to org.json.JSONObject().put("lane",lane).put("filename",name).put("sector",sector)
                .put("sha256",expectedSha).put("downloadBytes",file.length())
                .put("fitsTableRows",table.totalRows).put("rawCadences",table.times.size)
                .put("retainedCadences",rows.size).put("photometricProvenance",provenance)
        }
        val (a,pa)=read(aFile,aName,1,"FITS_A",aSha,18279,1325.2954950150029)
        val (b,pb)=read(bFile,bName,3,"FITS_B",bSha,12370,1385.9481910522495)
        assertTrue(a.last().btjd<b.first().btjd)
        val spanA=a.last().btjd-a.first().btjd
        val spanB=b.last().btjd-b.first().btjd
        val window=checkNotNull(HunterResiduals.periodWindow(spanA,spanB,1))
        val grid=window.gridPoints
        // Explicit fixture-only input namespace; no real roster digest is claimed.
        val input=hash("HUNTER_REAL_FITS_CUSTODY_PILOT_V1\n$aSha\n$bSha".toByteArray(Charsets.UTF_8))
        val key=HunterBlsCheckpoint.identity(listOf(input,tic,aSha,bSha).joinToString(":"),
            1,window.minimum,window.maximum,grid,a)
        val keyHex=key.joinToString(""){"%02x".format(it)}
        val validationHash=hash(HunterBlsCheckpoint.identity("HUNTER_FIXED_RANK_B_V1:"+keyHex,
            1,window.minimum,window.maximum,grid,b))
        // Same complete numerical search twice: actual independent in-memory
        // execution versus an interrupted/reopened actual disk spectrum.
        var directPrefix:TessFitsLightCurveEngine.BlsPrefix?=null
        val direct=checkNotNull(e.scanBoxLeastSquares(a,window.minimum,window.maximum,grid,
            stopExclusive=grid,savePrefix={if(it.count==grid)directPrefix=it.copy(scores=it.scores.copyOf())},
            collectShadowRegions=true,adaptiveRegions=false))
        val checkpoint=File(temp.root,"pilot-checkpoint").apply{mkdirs()}
        val archiveRoot=File(temp.root,"pilot-outcomes")
        val manifest=File(checkpoint,"standard.spectrum")
        val split=grid/2
        HunterFileSpectrum(manifest,key,grid).use{spectrum->
            assertNull(e.scanBoxLeastSquares(a,window.minimum,window.maximum,grid,
                stopExclusive=split,spectrum=spectrum,collectShadowRegions=true,adaptiveRegions=false))
            assertEquals(split,spectrum.count)
            assertNull(spectrum.completedOrderEvidence())
        }
        val (result,seal,archive)=HunterFileSpectrum(manifest,key,grid).use{spectrum->
            val result=checkNotNull(e.scanBoxLeastSquares(a,window.minimum,window.maximum,grid,spectrum=spectrum,
                collectShadowRegions=true,adaptiveRegions=false))
            assertEquals(direct,result)
            val prefix=checkNotNull(directPrefix)
            var ordinal=0
            spectrum.replay{score->assertEquals(prefix.scores[ordinal++].toRawBits(),score.toRawBits())}
            assertEquals(grid,ordinal)
            val seal=checkNotNull(spectrum.completedOrderEvidence())
            assertEquals(checkNotNull(result.maximumSignalResidue).toRawBits(),seal.rawMaximumSignalResidue.toRawBits())
            Triple(result,seal,spectrum.archiveCompletedOrder(archiveRoot,seal))
        }
        fun identity(p:org.json.JSONObject)=org.json.JSONObject().put("sector",p.getInt("sector"))
            .put("filename",p.getString("filename")).put("sha256",p.getString("sha256"))
        val productScope=org.json.JSONObject().put("scope","SELECTED_AB_PRODUCTS_IN_EXECUTION_ORDER_V1")
            .put("tic",tic).put("campaign",campaign).put("seedPair",pair)
            .put("discoveryProducts",org.json.JSONArray(listOf(identity(pa))))
            .put("validationProducts",org.json.JSONArray(listOf(identity(pb))))
        val scope=org.json.JSONObject().put("schema","HUNTER_EXECUTED_GRID_SCOPE_V1")
            .put("bindingStatus","PRODUCER_BOUND_SELECTED_EXECUTION_SCOPE_NOT_INDEPENDENTLY_RECONSTRUCTED")
            .put("tic",tic).put("campaign",campaign).put("seedPair",pair)
            .put("targetInputIdentitySha256",hash(input.toByteArray(Charsets.UTF_8)))
            .put("selectedProductPlanSha256",receipts.canonicalEvidenceSha256(productScope))
            .put("appliedMaskCount",0).put("appliedMaskSequenceSha256",receipts.canonicalEvidenceSha256(org.json.JSONArray()))
            .put("pass",1).put("band","STANDARD").put("algorithmRevision","SINTESYS_BLS_256_PHASE_V1")
            .put("phaseBins",256).put("maxWidthBins",25)
            .put("minimumPeriodBits",window.minimum.toRawBits().toString()).put("maximumPeriodBits",window.maximum.toRawBits().toString())
            .put("requestedGridPoints",grid).put("residualDiscoveryCadences",a.size).put("residualValidationCadences",b.size)
            .put("residualDiscoveryCadenceOrderSha256",receipts.cadenceOrderSha256(a))
            .put("residualValidationCadenceOrderSha256",receipts.cadenceOrderSha256(b))
            .put("residualCadencePreimageStatus","PRODUCER_ORDER_DIGESTS_ONLY_ORIGINAL_ROW_BYTES_UNAVAILABLE")
            .put("discoveryGridInputSha256",keyHex).put("validationSeriesIdentitySha256",validationHash)
        val box=result.diagnosticBox
        val scored=receipts.withCompletedBlsScore(org.json.JSONObject().put("band","STANDARD").put("pass",1)
            .put("discoverySpanDays",spanA).put("validationSpanDays",spanB)
            .put("gridDriftDays",window.gridDriftDays).put("requiredGridPoints",window.requiredGridPoints)
            .put("requestedWork",window.gridWork(a.size))
            .put("minimumDays",window.minimum).put("maximumDays",window.maximum)
            .put("phaseBins",256).put("maxWidthBins",25)
            .put("requestedGridPoints",grid).put("completedGridPoints",grid).put("remainingGridPoints",0)
            .put("executed",true).put("gridExecutionScope",scope)
            .put("gridExecutionScopeSha256",receipts.canonicalEvidenceSha256(scope)),
            key,result.uncensoredSde,result.maximumSignalResidue,result.weightingMode,result.detectionStatus,
            a.size,box?.periodDays,box?.epochBtjd,box?.durationHours,box?.depthPpm)
        receipts.withOrderedGridReadback(scored,seal,archive)
        val trace=com.synthesis.service.worker.HunterTargetOutcomeReceipt.AnalysisTrace()
        trace.note("PHOTOMETRY_A","RETURNED_ADMITTED_SERIES",org.json.JSONObject().put("cadences",a.size),0)
        trace.note("PHOTOMETRY_B","RETURNED_ADMITTED_SERIES",org.json.JSONObject().put("cadences",b.size),0)
        trace.beginPass(1,false);trace.grid(scored)
        // No science branch-end or actual Android cursor has been executed.
        val record=receipts.build(tic,campaign,pair,input,org.json.JSONObject(),
            org.json.JSONObject().put("discoveryFiles",org.json.JSONArray(listOf(aName)))
                .put("validationFiles",org.json.JSONArray(listOf(bName))).put("adaptiveSelectionEnabled",false),
            org.json.JSONArray(listOf(pa,pb)),listOf(scored),null,"WORKER_RETURNED_PRECOMMIT",
            null,null,null,null,null,null)
            .put("offlineTestFixture","ACTUAL_ARCHIVE_PAIR_TECHNICAL_ONLY_NOT_WORKER_EXECUTION")
            .put("analysisLaneTrace",trace.snapshot()).put("rawGridCustodyProtocol","HUNTER_BLS_RETAINED_RAW_V1")
        val metadata=receipts.gridInputMetadataPreimage(record,trace.snapshot(),null)
        assertEquals("OUTER_METADATA_PREIMAGES_MATCHED_NOT_PHOTOMETRIC_PREIMAGE",metadata.getString("status"))
        assertEquals(1,metadata.getInt("matchedGridMetadataCount"))
        assertTrue(metadata.isNull("independentRawFitsPreimage"))
        assertTrue(metadata.isNull("completeSearchFamilyMaximum"))
        assertFalse(metadata.getBoolean("calibrationEligible"))
        assertEquals(1,receipts.verifyDurableGridCustody(archiveRoot,record))
        val link=com.synthesis.service.worker.HunterSignalHistory.persistUnpromoted(
            archiveRoot,record.toString().toByteArray(Charsets.UTF_8))
        assertTrue(checkpoint.deleteRecursively())
        val committed=org.json.JSONObject(receipts.committedFromPrecommit(archiveRoot,link,tic,campaign,pair,input)
            .toString(Charsets.UTF_8))
        assertEquals(link,committed.getString("relatedPrecommitSha256"))
        assertEquals(1,receipts.verifyDurableGridCustody(archiveRoot,committed))
        // All actual score words remain available after deleting the grid's
        // original checkpoint, not merely a producer hash or winning score.
        val stored=archiveRoot.walkTopDown().single{it.name==archive.identitySha256+".bin"}
        java.io.DataInputStream(stored.inputStream().buffered()).use { data ->
            val header=ByteArray(108);data.readFully(header)
            assertEquals(seal.commitManifestSha256,hash(header))
            val prefix=checkNotNull(directPrefix)
            repeat(grid){i->assertEquals(prefix.scores[i].toRawBits(),data.readLong())}
            assertEquals(-1,data.read())
        }
        val wrongProduct=org.json.JSONObject(record.toString())
        wrongProduct.getJSONArray("verifiedProducts").getJSONObject(0).put("sha256","1".repeat(64))
        assertEquals(0,receipts.gridInputMetadataPreimage(wrongProduct,trace.snapshot(),null).getInt("matchedGridMetadataCount"))
        val wrongGrid=org.json.JSONObject(record.toString())
        val changed=wrongGrid.getJSONArray("completedGrids").getJSONObject(0)
        val changedScope=changed.getJSONObject("gridExecutionScope").put("discoveryGridInputSha256","2".repeat(64))
        changed.put("spectrumIdentitySha256","2".repeat(64))
            .put("gridExecutionScopeSha256",receipts.canonicalEvidenceSha256(changedScope))
        assertThrows(java.io.IOException::class.java){receipts.verifyDurableGridCustody(archiveRoot,wrongGrid)}
        // Additional source-preimage proof reuses the already computed
        // actual grid receipt. No new BLS search or scientific gate.
        val supplied=mapOf(aName to aFile,bName to bFile)
        val beforeReplay=committed.toString()
        val replay=receipts.verifySuppliedFitsGridInput(committed,supplied,e)
        assertEquals("SUPPLIED_FITS_GRID_INPUTS_MATCHED_SCOPED_PARTIAL",replay.getString("status"))
        assertEquals(2,replay.getInt("verifiedOriginalProductCount"))
        assertEquals(1,replay.getInt("matchedGridInputCount"))
        assertEquals(0,replay.getInt("replayedResidualMaskCount"))
        assertEquals("NOT_APPLICABLE_FIXED_PLAN",replay.getString("adaptiveMetadataReplayStatus"))
        assertTrue(replay.isNull("originalFitsRowOrdinalPreimage"))
        assertTrue(replay.isNull("historicalRawFluxPreimage"))
        assertTrue(replay.isNull("rankableStatistic"))
        assertTrue(replay.isNull("completeSearchFamilyMaximum"))
        assertFalse(replay.getBoolean("calibrationEligible"))
        assertEquals(beforeReplay,committed.toString())
        fun unresolved(r:org.json.JSONObject=committed,inputs:Map<String,File> =supplied,reason:String,
                       adaptive:org.json.JSONObject?=null){
            val proof=receipts.verifySuppliedFitsGridInput(r,inputs,e,adaptive)
            assertEquals("SUPPLIED_FITS_GRID_INPUT_REPLAY_UNRESOLVED",proof.getString("status"))
            assertEquals(reason,proof.getString("reason"))
            assertTrue(proof.isNull("completeSearchFamilyMaximum"))
            assertFalse(proof.getBoolean("calibrationEligible"))
        }
        unresolved(inputs=mapOf(aName to aFile),reason="SUPPLIED_PRODUCT_SET_MISMATCH")
        unresolved(inputs=mapOf(aName to bFile,bName to bFile),reason="SUPPLIED_ORIGINAL_SHA_OR_LENGTH_MISMATCH")
        val symlink=File(temp.root,"supplied-original-link.fits")
        java.nio.file.Files.createSymbolicLink(symlink.toPath(),aFile.toPath().toAbsolutePath())
        unresolved(inputs=mapOf(aName to symlink,bName to bFile),reason="SUPPLIED_ORIGINAL_NOT_REGULAR_FILE")
        val unknownProvenance=org.json.JSONObject(committed.toString())
        unknownProvenance.getJSONArray("verifiedProducts").getJSONObject(0)
            .getJSONObject("photometricProvenance").remove("fluxUnit")
        unresolved(r=unknownProvenance,reason="SUPPLIED_PHOTOMETRIC_PROVENANCE_MISMATCH")
        unresolved(r=wrongGrid,reason="REPLAY_DISCOVERY_GRID_INPUT_IDENTITY_MISMATCH")
        fun copyRecord()=org.json.JSONObject(committed.toString())
        fun completedGrids(r:org.json.JSONObject)=r.getJSONArray("completedGrids")
        val duplicate=copyRecord()
        completedGrids(duplicate).put(org.json.JSONObject(completedGrids(duplicate).getJSONObject(0).toString()))
        unresolved(r=duplicate,reason="DUPLICATE_OR_INVALID_GRID_INPUT_IDENTITY")
        val duplicateKey=copyRecord()
        completedGrids(duplicateKey).put(org.json.JSONObject(completedGrids(duplicateKey).getJSONObject(0).toString())
            .put("band","SHORT_REVIEW_ONLY"))
        unresolved(r=duplicateKey,reason="DUPLICATE_OR_INVALID_GRID_INPUT_IDENTITY")
        val badSpan=copyRecord()
        completedGrids(badSpan).getJSONObject(0).put("discoverySpanDays",spanA+.1)
        unresolved(r=badSpan,reason="REPLAY_GRID_SPAN_REQUIRED_POINTS_OR_WORK_MISMATCH")
        val badRequired=copyRecord()
        completedGrids(badRequired).getJSONObject(0).put("requiredGridPoints",window.requiredGridPoints+1)
        unresolved(r=badRequired,reason="REPLAY_GRID_SPAN_REQUIRED_POINTS_OR_WORK_MISMATCH")
        unresolved(reason="OUTER_ADAPTIVE_METADATA_CONTRADICTION",adaptive=org.json.JSONObject())
        val missingAdaptive=copyRecord()
        missingAdaptive.getJSONObject("selectedPlan").put("adaptiveSelectionEnabled",true)
        val partial=receipts.verifySuppliedFitsGridInput(missingAdaptive,supplied,e)
        assertEquals("SUPPLIED_FITS_GRID_INPUTS_MATCHED_SCOPED_PARTIAL",partial.getString("status"))
        assertEquals("ADAPTIVE_METADATA_PREIMAGE_UNAVAILABLE",partial.getString("adaptiveMetadataReplayStatus"))
        assertFalse(partial.getBoolean("calibrationEligible"))
        // Technical cancellation/heap-reserve checks only. This declared
        // synthetic mask over existing rows is NOT a recovered planet/pass.
        val syntheticMask=listOf(HunterEphemeris(tic,2.0,a.first().btjd,1.0))
        assertEquals(HunterResiduals.apply(a,syntheticMask),HunterResiduals.apply(a,syntheticMask,{}))
        assertThrows(java.util.concurrent.CancellationException::class.java){
            HunterResiduals.apply(a,syntheticMask){throw java.util.concurrent.CancellationException()}
        }
        assertThrows(TessFitsLightCurveEngine.FitsMemoryBudgetExceeded::class.java){
            e.requireSuppliedReplayHeap(Long.MAX_VALUE)
        }

        // Bounded adapter/route-preimage proof, not another blind grid,
        // pooled-B sensitivity exercise, or actual Android worker run.
        // Derive only the actual early branch condition from the unchanged
        // Kotlin result; no catalogue/spatial/other route is inferred.
        val qualifiesA=result.isSignificant&&result.weightingMode=="WEIGHTED_FLUX_ERR"&&
            HunterResiduals.coveragePass(1,result.distinctTransitEpochsCount)&&
            result.sde.isFinite()&&result.sde>=HunterResiduals.minimumSde(1)&&
            result.bestPeriodDays.isFinite()&&result.bestPeriodDays in window.minimum..window.maximum&&
            result.bestEpochBtjd.isFinite()&&result.transitDurationHours.isFinite()&&
            result.transitDurationHours>0.0&&result.transitDurationHours<6*result.bestPeriodDays
        val depthGate=if(qualifiesA)HunterResiduals.depthGate(result.transitDepthPpm) else null
        val actualEarlyReason=when{
            !qualifiesA->"DISCOVERY_GATE"
            depthGate!=null&&depthGate!=HunterResiduals.DepthGate.WITHIN->"DEPTH_"+depthGate.name
            else->null
        }
        // When A passes, the existing fixture does not establish a later
        // provider/B branch. Use an explicitly different adapter namespace,
        // not an invented actual worker reason.
        val rankReason=actualEarlyReason?:"OFFLINE_ADAPTER_PARITY"
        val fixtureRoute=org.json.JSONObject()
            .put("scope","EXISTING_REAL_PAIR_SELECTED_KOTLIN_ADAPTER_NOT_WORKER_EXECUTION")
            .put("earlyWorkerPredicateStatus",if(actualEarlyReason==null)
                "LATER_BRANCH_UNVERIFIED_ADAPTER_ONLY" else "EXACT_A_EARLY_PREDICATE_REPRODUCED_ADAPTER_ONLY")
            .put("actualEarlyBranchReason",actualEarlyReason?:org.json.JSONObject.NULL)
            .put("rankReason",rankReason)
            .put("completeFamilyMaximum",org.json.JSONObject.NULL)
            .put("calibrationEligible",false)
        assertTrue(fixtureRoute.isNull("completeFamilyMaximum"))
        assertFalse(fixtureRoute.getBoolean("calibrationEligible"))
        val selected=result.shadowRegionTrials.toList()
        assertTrue("No applicable selected Kotlin ranks; stop scoped proof, do not substitute a trial",
            selected.isNotEmpty())
        assertTrue("Existing INDEX_ROSTER A-selected policy must return at most three ranks without truncation",
            selected.size<=3)
        assertEquals(selected.size,selected.distinct().size)
        // Reconstruct the original three greedy separated A nominations
        // from the already retained independent in-memory score words.
        // This is a read-only ordinal check, not another BLS search.
        val dominant=checkNotNull(result.diagnosticBox).periodDays
        val step=(kotlin.math.ln(window.maximum)-kotlin.math.ln(window.minimum))/(grid-1)
        fun periodAt(index:Int)=when(index){
            0->window.maximum
            grid-1->window.minimum
            else->window.maximum*kotlin.math.exp(-index*step)
        }
        val originalPowers=checkNotNull(directPrefix).scores
        val chosenFrequencies=mutableListOf(1.0/dominant)
        val independentOrdinals=ArrayList<Int>()
        repeat(3){
            var chosen=-1;var power=0.0
            for(i in 0 until grid){
                val candidate=originalPowers[i]
                if(candidate.isFinite()&&candidate>power){
                    val f=1.0/periodAt(i)
                    if(f.isFinite()&&chosenFrequencies.none{
                            kotlin.math.abs(it-f)*spanA.coerceAtLeast(.1)<1.0}){
                        chosen=i;power=candidate
                    }
                }
            }
            if(chosen>=0){
                independentOrdinals.add(chosen);chosenFrequencies.add(1.0/periodAt(chosen))
            }
        }
        assertEquals(selected.map{it.toRawBits()},independentOrdinals.map{periodAt(it).toRawBits()})
        val rankGrid=org.json.JSONObject(scored.toString()).put("selectedRankRoster",org.json.JSONObject()
            .put("scope","A_NOMINATIONS_ONLY_NOT_EXECUTION_OR_INDEPENDENT_SEARCH")
            .put("nativeRequestedRanks",result.periodogram.map{it.periodDays}.distinct().size)
            .put("nativeOrderedPeriodBitsSha256",receipts.orderedRankPeriodsSha256(
                result.periodogram.map{it.periodDays}.distinct()))
            .put("alternateRequestedRanks",selected.size)
            .put("alternateOrderedPeriodBitsSha256",receipts.orderedRankPeriodsSha256(selected)))
        // The real A/B grid-input scope and ordinal proof above remain
        // unchanged. A-only refits consume precisely the returned A ranks.
        val rankRoot=File(temp.root,"real-pair-selected-kotlin-adapter").apply{mkdirs()}
        val rankLane="KOTLIN_FIXED_SIGNAL_RESIDUE_V1"
        fun journal()=com.synthesis.service.worker.HunterAlternativeCheckpoint(
            rankRoot,hash(key),1,rankReason,selected)
        val deadline=System.nanoTime()+60_000_000_000L
        fun checkRankBudget(){
            if(System.nanoTime()-deadline>=0L)throw java.util.concurrent.CancellationException("Scoped adapter time budget")
        }
        val nominated=ArrayList<Long>()
        var bEvaluations=0
        fun nominate(period:Double):org.json.JSONObject {
            checkRankBudget()
            // No B flux, epoch or duration influences this fit.
            assertEquals(selected[nominated.size].toRawBits(),period.toRawBits())
            nominated.add(period.toRawBits())
            assertTrue(nominated.size<=3)
            return com.synthesis.service.worker.fixedRankNomination(
                e.refitFixedBoxScoreForReview(a,period,::checkRankBudget))
        }
        // First actual nomination must reach its durable A commit; then
        // expire the slice before any fixed-B callback or B row is written.
        val paused=journal().resumeSealed(validationHash,rankLane,::checkRankBudget,
            sliceExpired={nominated.isNotEmpty()},nominateA=::nominate,
            evaluateB={error("Fixed B must not run before resuming the durable A seal")})
        assertFalse(paused.complete)
        assertEquals(selected.size,paused.required)
        assertTrue(paused.outcomes.isEmpty())
        assertEquals(listOf(selected.first().toRawBits()),nominated)
        val firstAFile=rankRoot.walkTopDown().single{it.name=="0-A.json"}
        val firstABytes=firstAFile.readBytes()
        assertFalse(rankRoot.walkTopDown().any{it.name.endsWith("-B.json")})
        fun fixedB(geometry:org.json.JSONObject):org.json.JSONObject {
            checkRankBudget()
            assertArrayEquals(firstABytes,firstAFile.readBytes())
            bEvaluations++;assertTrue(bEvaluations<=selected.size)
            // Actual worker helper evaluates only geometry from the
            // committed A seal. No B period/epoch/duration re-fit.
            return com.synthesis.service.worker.evaluateSealedKotlinTrial(
                geometry,a,b,::checkRankBudget){data,p0,t0,d0->
                val shape=e.computeOddEvenAndSecondary(data,p0,t0,d0)
                PlanetHunterPolicy.passesVeto(shape.oddEvenSigmaDiff,shape.secondarySnr)
            }
        }
        val complete=journal().resumeSealed(validationHash,rankLane,::checkRankBudget,
            sliceExpired={false},nominateA=::nominate,evaluateB=::fixedB)
        assertTrue(complete.complete)
        assertEquals(selected.map{it.toRawBits()},nominated)
        assertEquals(selected.size,complete.outcomes.size)
        val tested=complete.outcomes.count{it.optString("outcome")=="BOX_TESTED"}
        assertTrue("No actual estimable A box reached fixed B; scoped proof not achieved",tested>0)
        assertEquals(tested,bEvaluations)
        assertArrayEquals(firstABytes,firstAFile.readBytes())
        complete.outcomes.forEachIndexed{i,row->
            assertEquals(i+1,row.getInt("rank"))
            assertEquals(selected[i].toRawBits(),row.getDouble("trialPeriodDays").toRawBits())
            val discovery=row.getJSONObject("discoveryScore")
            assertFalse(discovery.getBoolean("usesHoldoutFlux"))
            val sealText=row.getString("aSealPayload")
            assertEquals(row.getString("aSealSha256"),hash(sealText.toByteArray(Charsets.UTF_8)))
            val wrapper=org.json.JSONObject(sealText)
            assertEquals("A",wrapper.getString("stage"))
            assertEquals(selected[i].toRawBits().toString(),wrapper.getString("periodBits"))
            if(row.optString("outcome")=="BOX_TESTED"){
                val geometry=discovery.getJSONObject("geometry")
                val held=row.getJSONObject("box")
                for(field in listOf("epochBtjd","durationHours","depthPpm"))
                    assertEquals(geometry.getDouble(field).toRawBits(),held.getDouble(field).toRawBits())
                assertEquals(geometry.getDouble("periodDays").toRawBits(),held.getDouble("trialPeriodDays").toRawBits())
                assertEquals("RETURNED_FIXED_A_BOX",row.getString("holdoutEvaluation"))
            }else{
                assertEquals("NO_ESTIMABLE_BOX",row.getString("outcome"))
                assertEquals("NOT_RUN_NO_ESTIMABLE_A_BOX",row.getString("holdoutEvaluation"))
                assertFalse(row.has("box"))
            }
        }
        // A second reopen must use authenticated exact A/B rows without
        // executing any additional refit or fixed-B evaluation.
        val recovered=journal().resumeSealed(validationHash,rankLane,::checkRankBudget,
            sliceExpired={false},nominateA={error("Unexpected discovery refit on recovery")},
            evaluateB={error("Unexpected B reevaluation on recovery")})
        assertTrue(recovered.complete)
        assertEquals(complete.outcomes.map{receipts.canonicalEvidenceSha256(it)},
            recovered.outcomes.map{receipts.canonicalEvidenceSha256(it)})
        val rankEvidence=complete.discoveryScoreEvidence()
            .put("originGridInputSha256",rankGrid.getString("spectrumIdentitySha256"))
            .put("originGridExecutionScopeSha256",rankGrid.getString("gridExecutionScopeSha256"))
            .put("originGridOrdinalScoreSha256",rankGrid.getJSONObject("orderedScoreReadback").getString("ordinalScoreSha256"))
        val selectedProof=receipts.selectedRankPreimage(rankGrid,org.json.JSONArray(complete.outcomes),
            rankEvidence,false,reason=rankReason,checkActive=::checkRankBudget)
        assertEquals("RETURNED_SELECTED_RANK_PREIMAGE_AND_A_SEALS_RECONSTRUCTED",selectedProof.getString("status"))
        assertEquals(selected.size,selectedProof.getInt("returnedRanks"))
        val ordinalBytes=java.io.ByteArrayOutputStream()
        java.io.DataOutputStream(ordinalBytes).use{out->
            out.write("HUNTER_SELECTED_RANK_GRID_ORDINALS_V1\n".toByteArray(Charsets.UTF_8))
            out.write(keyHex.toByteArray(Charsets.US_ASCII))
            independentOrdinals.forEachIndexed{i,ordinal->
                out.writeInt(ordinal);out.writeLong(selected[i].toRawBits())
            }
        }
        assertEquals(hash(ordinalBytes.toByteArray()),selectedProof.getString("selectedGridOrdinalAndPeriodBitsSha256"))
        assertFalse(selectedProof.getBoolean("rawPhotometryPreimageVerified"))
        assertTrue(rankEvidence.isNull("completeSearchFamilyMaximum"))
        assertFalse(rankEvidence.getBoolean("calibrationEligible"))
        assertTrue(fixtureRoute.optString("scope").endsWith("ADAPTER_NOT_WORKER_EXECUTION"))
        // Research-only host JNI substage; ordinary JVM suites do not ship
        // a host shared library. The dedicated research harness requires the
        // execution marker, so a missing JNI backend cannot pass that run.
        if(System.getProperty("sintesys.research.requireNativeRankProof")=="true"){
            val nativeDeadline=System.nanoTime()+90_000_000_000L
            fun nativeBudget(){
                if(System.nanoTime()-nativeDeadline>=0L)
                    throw java.util.concurrent.CancellationException("Scoped native adapter time budget")
            }
            // Exact original top-12 insertion policy, verified independently
            // by score descending then first ordinal (strict > on ties).
            // A single linear pass with at most 12 retained ordinals.
            val nativeOrdinals=ArrayList<Int>(12)
            for(i in 0 until grid){
                if((i and 1023)==0)nativeBudget()
                val j=nativeOrdinals.indexOfFirst{originalPowers[i]>originalPowers[it]}
                    .let{if(it<0)nativeOrdinals.size else it}
                if(j<12){
                    if(nativeOrdinals.size==12)nativeOrdinals.removeAt(11)
                    nativeOrdinals.add(j,i)
                }
            }
            val orderedNative=result.periodogram.map{it.periodDays}.distinct()
            assertTrue(orderedNative.isNotEmpty()&&orderedNative.size<=12)
            assertEquals(orderedNative.map{it.toRawBits()},
                nativeOrdinals.map{periodAt(it).toRawBits()})
            assertEquals(nativeOrdinals.map{originalPowers[it].toRawBits()},
                result.periodogram.map{it.signalResidue.toRawBits()})
            // Reuse the exact production JNI adapter, never a Kotlin
            // substitute or the existing Android Bionic shared object.
            val prepared=checkNotNull(AstropyBls.prepare(a,::nativeBudget)){
                "Required host JNI preparation unavailable; proof not achieved"
            }
            val nativeRoot=File(temp.root,"real-pair-selected-native-adapter").apply{mkdirs()}
            val nativeLane="ASTROPY_FIXED_LOGLIKELIHOOD_V1"
            fun nativeJournal()=com.synthesis.service.worker.HunterAlternativeCheckpoint(
                nativeRoot,hash(key),1,"ASTROPY_NATIVE_REVIEW",orderedNative)
            val nativeNominations=ArrayList<Long>()
            val likelihoodA=ArrayList<Double?>()
            var nativeBCalls=0
            fun nominateNative(period:Double):org.json.JSONObject{
                nativeBudget()
                assertEquals(orderedNative[nativeNominations.size].toRawBits(),period.toRawBits())
                nativeNominations.add(period.toRawBits())
                val fit=prepared.fit(period,::nativeBudget)
                likelihoodA.add(fit?.likelihood)
                return com.synthesis.service.worker.nativeRankNomination(fit)
            }
            val pausedNative=nativeJournal().resumeSealed(validationHash,nativeLane,::nativeBudget,
                sliceExpired={nativeNominations.isNotEmpty()},nominateA=::nominateNative,
                evaluateB={error("Native B cannot execute before durable A seal")})
            assertFalse(pausedNative.complete)
            assertEquals(orderedNative.size,pausedNative.required)
            assertTrue(pausedNative.outcomes.isEmpty())
            assertEquals(listOf(orderedNative.first().toRawBits()),nativeNominations)
            val firstNativeFile=nativeRoot.walkTopDown().single{it.name=="0-A.json"}
            val firstNativeA=firstNativeFile.readBytes()
            assertFalse(nativeRoot.walkTopDown().any{it.name.endsWith("-B.json")})
            val nativeComplete=nativeJournal().resumeSealed(validationHash,nativeLane,::nativeBudget,
                sliceExpired={false},nominateA=::nominateNative,evaluateB={geometry->
                    nativeBudget()
                    assertArrayEquals(firstNativeA,firstNativeFile.readBytes())
                    nativeBCalls++;assertTrue(nativeBCalls<=orderedNative.size)
                    com.synthesis.service.worker.evaluateSealedNativeTrial(geometry,a,b,::nativeBudget){data,p0,t0,d0->
                        val shape=e.computeOddEvenAndSecondary(data,p0,t0,d0)
                        PlanetHunterPolicy.passesVeto(shape.oddEvenSigmaDiff,shape.secondarySnr)
                    }
                })
            assertTrue(nativeComplete.complete)
            assertEquals(orderedNative.map{it.toRawBits()},nativeNominations)
            assertEquals(orderedNative.size,nativeComplete.outcomes.size)
            val nativeTested=nativeComplete.outcomes.count{it.optString("outcome")=="BOX_TESTED"}
            assertTrue("No native estimable A box tested on fixed B",nativeTested>0)
            assertEquals(nativeTested,nativeBCalls)
            assertArrayEquals(firstNativeA,firstNativeFile.readBytes())
            nativeComplete.outcomes.forEachIndexed{i,row->
                assertEquals(i+1,row.getInt("rank"))
                assertEquals(orderedNative[i].toRawBits(),row.getDouble("trialPeriodDays").toRawBits())
                val discovery=row.getJSONObject("discoveryScore")
                assertEquals(nativeLane,discovery.getString("lane"))
                assertFalse(discovery.getBoolean("usesHoldoutFlux"))
                val sealText=row.getString("aSealPayload")
                assertEquals(row.getString("aSealSha256"),hash(sealText.toByteArray(Charsets.UTF_8)))
                val wrapper=org.json.JSONObject(sealText)
                assertEquals("A",wrapper.getString("stage"))
                assertEquals(orderedNative[i].toRawBits().toString(),wrapper.getString("periodBits"))
                // Native source exposes conditional likelihood but not the
                // number of estimable/nonrepresentable template windows.
                assertTrue(discovery.isNull("estimableTemplateWindows"))
                assertTrue(discovery.isNull("nonrepresentableTemplateWindows"))
                val score=likelihoodA[i]
                if(score==null){
                    assertEquals("NO_ESTIMABLE_BOX",row.getString("outcome"))
                    assertEquals("NOT_RUN_NO_ESTIMABLE_A_BOX",row.getString("holdoutEvaluation"))
                    assertEquals("SCORE_UNAVAILABLE",discovery.getString("scoreStatus"))
                    assertTrue(discovery.isNull("rawScore"))
                    assertFalse(row.has("box"))
                }else{
                    assertTrue(score.isFinite())
                    assertEquals("BOX_TESTED",row.getString("outcome"))
                    assertEquals("FINITE_UNCENSORED_SCORE",discovery.getString("scoreStatus"))
                    assertEquals(score.toRawBits(),discovery.getDouble("rawScore").toRawBits())
                    val geometry=discovery.getJSONObject("geometry")
                    val held=row.getJSONObject("box")
                    for(field in listOf("periodDays","epochBtjd","durationHours","relativeDepth",
                        "conditionalDepthError","logLikelihood","conditionalSnr"))
                        assertEquals(geometry.getDouble(field).toRawBits(),held.getDouble(field).toRawBits())
                    assertEquals(score.toRawBits(),geometry.getDouble("logLikelihood").toRawBits())
                    assertEquals("RETURNED_FIXED_A_BOX",row.getString("holdoutEvaluation"))
                }
            }
            val nativeRecovered=nativeJournal().resumeSealed(validationHash,nativeLane,::nativeBudget,
                sliceExpired={false},nominateA={error("Unexpected native discovery refit on reopen")},
                evaluateB={error("Unexpected native holdout reevaluation on reopen")})
            assertTrue(nativeRecovered.complete)
            assertEquals(nativeComplete.outcomes.map{receipts.canonicalEvidenceSha256(it)},
                nativeRecovered.outcomes.map{receipts.canonicalEvidenceSha256(it)})
            val nativeEvidence=nativeComplete.discoveryScoreEvidence()
                .put("originGridInputSha256",rankGrid.getString("spectrumIdentitySha256"))
                .put("originGridExecutionScopeSha256",rankGrid.getString("gridExecutionScopeSha256"))
                .put("originGridOrdinalScoreSha256",rankGrid.getJSONObject("orderedScoreReadback").getString("ordinalScoreSha256"))
            val nativeProof=receipts.selectedRankPreimage(rankGrid,org.json.JSONArray(nativeComplete.outcomes),
                nativeEvidence,true,reason="ASTROPY_NATIVE_REVIEW",checkActive=::nativeBudget)
            assertEquals("RETURNED_SELECTED_RANK_PREIMAGE_AND_A_SEALS_RECONSTRUCTED",nativeProof.getString("status"))
            assertEquals(orderedNative.size,nativeProof.getInt("returnedRanks"))
            val nativeOrdinalBytes=java.io.ByteArrayOutputStream()
            java.io.DataOutputStream(nativeOrdinalBytes).use{out->
                out.write("HUNTER_SELECTED_RANK_GRID_ORDINALS_V1\n".toByteArray(Charsets.UTF_8))
                out.write(keyHex.toByteArray(Charsets.US_ASCII))
                nativeOrdinals.forEachIndexed{i,ordinal->
                    out.writeInt(ordinal);out.writeLong(orderedNative[i].toRawBits())
                }
            }
            assertEquals(hash(nativeOrdinalBytes.toByteArray()),nativeProof.getString("selectedGridOrdinalAndPeriodBitsSha256"))
            val summary=com.synthesis.service.worker.summarizeNativeTrialEvidence(org.json.JSONObject(),nativeComplete)
            val best=checkNotNull(likelihoodA.filterNotNull().maxOrNull())
            assertEquals(best.toRawBits(),summary.getDouble("logLikelihood").toRawBits())
            assertEquals(nativeTested,summary.getInt("evaluated"))
            assertFalse(nativeProof.getBoolean("rawPhotometryPreimageVerified"))
            assertTrue(nativeEvidence.isNull("completeSearchFamilyMaximum"))
            assertFalse(nativeEvidence.getBoolean("calibrationEligible"))
            // This proves the source-equivalent host adapter only. The
            // worker/original Android binary and whole family remain open.
            println("REAL_NATIVE_RANK_ADAPTER_SOURCE_EQUIVALENT_PASS_NOT_WORKER_NOT_FAP")
        }
        // Proof metadata and actual observation files remain local. The
        // existing whole-grid receipt is not upgraded to worker closure.
        assertEquals(beforeReplay,committed.toString())
        assertEquals(aSha,fileHash(aFile));assertEquals(bSha,fileHash(bFile))
    }

    @Test fun actualWindowCountsMatchFixedTrialAndSurviveInterruptedScoreCommit() {
        // Explicit numerical fixture, not astronomy or a calibration control.
        val rows=List(96){ i->
            val t=i*.143+(i%3)*.0004
            val f=if(i%9==0)-.018 else .0001*(i%7)
            RawFitsCadence(t,1+f,f,.0004+(i%5)*.00003)
        }
        val e=engine()
        val grid=9;val min=.6;val max=3.0
        val key=HunterBlsCheckpoint.identity("synthetic-window-counts",1,min,max,grid,rows)
        val manifest=File(temp.root,"window-counts.spectrum")
        val data=File(manifest.path+".window-counts")
        val direct=e.runBoxLeastSquares(rows,min,max,grid)
        val oldManifest:ByteArray
        val oldStatusCommit:Pair<File,ByteArray>
        HunterFileSpectrum(manifest,key,grid).use{spectrum->
            spectrum.enableWindowCountJournal()
            assertTrue(spectrum.recordsWindowCounts)
            assertNull(e.scanBoxLeastSquares(rows,min,max,grid,stopExclusive=4,spectrum=spectrum))
            assertEquals(4,spectrum.count)
            assertNull(spectrum.completedWindowCountEvidence())
        }
        oldManifest=manifest.readBytes()
        oldStatusCommit=temp.root.listFiles()!!.single{it.name.startsWith(manifest.name+".window-commit-")}
            .let{it to it.readBytes()}
        val completed=HunterFileSpectrum(manifest,key,grid).use{spectrum->
            spectrum.enableWindowCountJournal()
            assertTrue(spectrum.recordsWindowCounts)
            assertEquals(direct,checkNotNull(e.scanBoxLeastSquares(rows,min,max,grid,spectrum=spectrum)))
            checkNotNull(spectrum.completedWindowCountEvidence())
        }
        // Model interruption between publishing a future status commit and
        // selecting that future score manifest. Existing prefix is authoritative;
        // append-only suffixes from the future cannot be reused.
        manifest.writeBytes(oldManifest)
        oldStatusCommit.first.writeBytes(oldStatusCommit.second)
        val future=File(manifest.path+".window-commit-"+completed.scoreManifestSha256)
        val futureBytes=future.readBytes()
        val saved=File(temp.root,"future-status-commit-copy").apply{writeBytes(futureBytes)}
        assertTrue(future.delete())
        java.nio.file.Files.createSymbolicLink(future.toPath(),saved.toPath())
        HunterFileSpectrum(manifest,key,grid).use{spectrum->
            spectrum.enableWindowCountJournal()
            assertTrue(spectrum.recordsWindowCounts)
            // Never follow the orphan future symlink. The old selector is
            // different, so replace only the unselected future link itself.
            assertEquals(direct,checkNotNull(e.scanBoxLeastSquares(rows,min,max,grid,spectrum=spectrum)))
            assertEquals(completed,spectrum.completedWindowCountEvidence())
        }
        assertFalse(java.nio.file.Files.isSymbolicLink(future.toPath()))
        assertArrayEquals(futureBytes,saved.readBytes())
        // A corrupt regular future object must also permit deterministic
        // recovery without rewriting any selected prior status object.
        manifest.writeBytes(oldManifest)
        oldStatusCommit.first.writeBytes(oldStatusCommit.second)
        future.appendBytes(byteArrayOf(1))
        val restored=HunterFileSpectrum(manifest,key,grid).use{spectrum->
            assertEquals(4,spectrum.count)
            spectrum.enableWindowCountJournal()
            assertTrue(spectrum.recordsWindowCounts)
            assertEquals(4*12L,data.length())
            assertEquals(direct,checkNotNull(e.scanBoxLeastSquares(rows,min,max,grid,spectrum=spectrum)))
            val evidence=checkNotNull(spectrum.completedWindowCountEvidence())
            assertEquals(completed,evidence)
            evidence
        }
        assertEquals(grid,restored.evaluatedOrdinals)
        assertEquals(0,restored.unknownOrdinals)
        assertEquals(0,restored.untrustworthyOrdinals)
        assertEquals(0,restored.arithmeticInvalidOrdinals)
        assertEquals(0,restored.nonrepresentableWindowOrdinals)
        assertEquals(0,restored.inconsistentPositiveOrdinals)
        val step=(kotlin.math.ln(max)-kotlin.math.ln(min))/(grid-1)
        var finiteTotal=0L
        java.io.DataInputStream(data.inputStream().buffered()).use{input->
            repeat(grid){i->
                val period=when(i){0->max;grid-1->min;else->max*kotlin.math.exp(-i*step)}
                val fixed=checkNotNull(e.scanBoxLeastSquares(rows,period,period,fixedTrialOnly=true))
                val finite=checkNotNull(fixed.fixedTrialEstimableWindows)
                val nonrep=checkNotNull(fixed.fixedTrialNonrepresentableWindows)
                assertEquals(finite,input.readInt())
                assertEquals(nonrep,input.readInt())
                assertEquals(0,input.readInt())
                finiteTotal+=finite
            }
            assertEquals(-1,input.read())
        }
        assertEquals(finiteTotal,restored.finiteInformationWindows)
        HunterFileSpectrum(manifest,key,grid).use{spectrum->
            spectrum.enableWindowCountJournal()
            assertThrows(java.util.concurrent.CancellationException::class.java){
                spectrum.completedWindowCountEvidence{throw java.util.concurrent.CancellationException()}
            }
            assertEquals(restored,spectrum.completedWindowCountEvidence())
            // Complete readback rejects extra status or score bytes rather
            // than treating a valid prefix as the entire committed grid.
            val committedData=data.readBytes()
            data.appendBytes(byteArrayOf(1))
            assertNull(spectrum.completedWindowCountEvidence())
            data.writeBytes(committedData)
            val scores=File(manifest.path+".scores")
            val committedScores=scores.readBytes()
            scores.appendBytes(byteArrayOf(1))
            assertNull(spectrum.completedWindowCountEvidence())
            scores.writeBytes(committedScores)
            assertEquals(restored,spectrum.completedWindowCountEvidence())
        }
    }

    @Test fun windowCountCheckpointDistinguishesZeroNoInformationNonrepresentableAndLegacy() {
        val key=ByteArray(32){(it*7).toByte()}
        val manifest=File(temp.root,"window-status.spectrum")
        val grid=8
        val peak=TessFitsLightCurveEngine.BlsPeak(0,.01,0,1,.02)
        val evidence=HunterFileSpectrum(manifest,key,grid).use{spectrum->
            spectrum.enableWindowCountJournal()
            // Synthetic journal protocol cases, not reconstructed measurements.
            spectrum.appendWindowCounts(.01,2,0,false)
            spectrum.appendWindowCounts(0.0,3,0,false)
            spectrum.appendWindowCounts(0.0,0,0,false)
            spectrum.appendWindowCounts(.005,1,1,false) // finite score does not hide a nonrepresentable trial
            spectrum.appendWindowCounts(0.0,2,0,true)
            spectrum.appendWindowCounts(.004,0,0,false) // inconsistent positive without a finite window
            spectrum.appendWindowCounts(.003,0,1,true) // overlapping reasons counted separately
            spectrum.append(0.0) // unknown status is never inferred from raw zero
            spectrum.commit(grid,peak)
            checkNotNull(spectrum.completedWindowCountEvidence())
        }
        assertEquals(1,evidence.positiveFiniteOrdinals)
        assertEquals(1,evidence.estimableZeroOrdinals)
        assertEquals(1,evidence.noEstimableWindowOrdinals)
        assertEquals(4,evidence.untrustworthyOrdinals)
        assertEquals(1,evidence.unknownOrdinals)
        assertEquals(2,evidence.arithmeticInvalidOrdinals)
        assertEquals(2,evidence.nonrepresentableWindowOrdinals)
        assertEquals(2,evidence.inconsistentPositiveOrdinals)
        assertEquals(8L,evidence.finiteInformationWindows)
        assertEquals(2L,evidence.nonrepresentableWindows)
        assertFalse(evidence.allOrdinalsStatusKnownAndArithmeticValid)
        val statusCommit=File(manifest.path+".window-commit-"+evidence.scoreManifestSha256)
        val exactCommit=statusCommit.readBytes()
        statusCommit.appendBytes(byteArrayOf(1))
        HunterFileSpectrum(manifest,key,grid).use{spectrum->
            spectrum.enableWindowCountJournal()
            assertFalse(spectrum.recordsWindowCounts)
            assertNull(spectrum.completedWindowCountEvidence())
        }
        statusCommit.writeBytes(exactCommit)
        val status=File(manifest.path+".window-counts")
        java.io.RandomAccessFile(status,"rw").use{r->r.seek(4);r.writeInt(7)}
        HunterFileSpectrum(manifest,key,grid).use{spectrum->
            // Scores are still the exact old valid checkpoint; damaged status
            // cannot be certified or used to change the operational gate.
            assertEquals(grid,spectrum.count)
            spectrum.enableWindowCountJournal()
            assertFalse(spectrum.recordsWindowCounts)
            assertNull(spectrum.completedWindowCountEvidence())
            assertNotNull(spectrum.completedOrderEvidence())
        }
        // A dangling sidecar link must not create its target when the
        // experimental writer opens a new score checkpoint.
        val linked=File(temp.root,"window-dangling.spectrum")
        val missing=File(temp.root,"must-not-be-created")
        val link=File(linked.path+".window-counts")
        java.nio.file.Files.createSymbolicLink(link.toPath(),missing.toPath())
        HunterFileSpectrum(linked,key,2).use{spectrum->
            spectrum.enableWindowCountJournal()
            assertFalse(spectrum.recordsWindowCounts)
            assertFalse(missing.exists())
            spectrum.append(0.0);spectrum.append(0.0)
            spectrum.commit(2,TessFitsLightCurveEngine.BlsPeak(-1,0.0,0,1,0.0))
            assertNull(spectrum.completedWindowCountEvidence())
        }
        assertTrue(java.nio.file.Files.isSymbolicLink(link.toPath()))
        assertFalse(missing.exists())
        val legacy=File(temp.root,"window-legacy.spectrum")
        HunterFileSpectrum(legacy,key,2).use{spectrum->
            spectrum.append(0.0);spectrum.append(0.0)
            spectrum.commit(2,TessFitsLightCurveEngine.BlsPeak(-1,0.0,0,1,0.0))
        }
        HunterFileSpectrum(legacy,key,2).use{spectrum->
            spectrum.enableWindowCountJournal()
            assertFalse(spectrum.recordsWindowCounts)
            assertNull(spectrum.completedWindowCountEvidence())
            assertNotNull(spectrum.completedOrderEvidence())
        }
    }

    @Test fun retainedWindowStatusWordsResumeAndVerifyIndependentlyAfterCleanup() {
        // Explicit synthetic protocol cases; never an astronomical likelihood.
        val checkpoint=File(temp.root,"window-status-disposable").apply{mkdirs()}
        val custody=File(temp.root,"independent-window-custody")
        val manifest=File(checkpoint,"score.spectrum")
        val key=ByteArray(32){(it*11).toByte()}
        val grid=2051
        val (ordered,status,scoreArchive)=HunterFileSpectrum(manifest,key,grid).use{spectrum->
            spectrum.enableWindowCountJournal()
            repeat(grid){i->when(i%6){
                0->spectrum.appendWindowCounts(.05,2,0,false)
                1->spectrum.appendWindowCounts(0.0,3,0,false)
                2->spectrum.appendWindowCounts(0.0,0,0,false)
                3->spectrum.appendWindowCounts(0.0,0,1,true)
                4->spectrum.appendWindowCounts(.01,0,0,false)
                else->spectrum.append(0.0) // unknown producer status, not zero estimability
            }}
            spectrum.commit(grid,TessFitsLightCurveEngine.BlsPeak(0,.05,0,1,.01))
            val ordered=checkNotNull(spectrum.completedOrderEvidence())
            val status=checkNotNull(spectrum.completedWindowCountEvidence())
            Triple(ordered,status,spectrum.archiveCompletedOrder(custody,ordered))
        }
        val originalCommit=File(manifest.path+".window-commit-"+status.scoreManifestSha256).readBytes()
        val originalStatus=File(manifest.path+".window-counts").readBytes()
        fun hash(x:ByteArray)=java.security.MessageDigest.getInstance("SHA-256").digest(x)
            .joinToString(""){"%02x".format(it)}
        assertEquals(104,originalCommit.size)
        assertEquals(12*grid,originalStatus.size)
        assertEquals(hash(originalCommit),status.statusCommitSha256)
        assertEquals(hash(originalStatus),status.statusBytesSha256)
        assertTrue(status.unknownOrdinals>0&&status.untrustworthyOrdinals>0)
        assertTrue(status.arithmeticInvalidOrdinals>0&&status.nonrepresentableWindowOrdinals>0)
        assertFalse(status.allOrdinalsStatusKnownAndArithmeticValid)
        val descriptor=HunterFileSpectrum.windowStatusArchiveDescriptor(ordered,status)
        assertEquals(scoreArchive.identitySha256,descriptor.scoreArchiveIdentitySha256)
        assertEquals(104L+12L*grid,descriptor.bytes)
        assertTrue(descriptor.bytes>16_384)
        var calls=0
        HunterFileSpectrum(manifest,key,grid).use{spectrum->
            spectrum.enableWindowCountJournal()
            assertEquals(status,spectrum.completedWindowCountEvidence())
            assertThrows(java.io.IOException::class.java){
                spectrum.archiveCompletedWindowCounts(custody,ordered,scoreArchive,status,
                    checkSpace={remaining->assertTrue(remaining>0);throw java.io.IOException("synthetic resource denial")})
            }
            assertThrows(java.util.concurrent.CancellationException::class.java){
                spectrum.archiveCompletedWindowCounts(custody,ordered,scoreArchive,status,
                    checkReadback={if(++calls==4)throw java.util.concurrent.CancellationException()})
            }
        }
        val partial=custody.walkTopDown().single{it.name==descriptor.identitySha256+".bin.part"}
        assertEquals(104L+16_384L,partial.length())
        assertFalse(custody.walkTopDown().any{it.name==descriptor.identitySha256+".bin"})
        java.io.RandomAccessFile(partial,"rw").use{r->r.seek(108);val b=r.read();r.seek(108);r.write(b xor 1)}
        HunterFileSpectrum(manifest,key,grid).use{spectrum->
            spectrum.enableWindowCountJournal()
            assertEquals(descriptor,spectrum.archiveCompletedWindowCounts(custody,ordered,scoreArchive,status))
            assertEquals(descriptor,spectrum.archiveCompletedWindowCounts(custody,ordered,scoreArchive,status,
                checkSpace={error("duplicate retained status must not allocate a copy")}))
        }
        val statusFile=custody.walkTopDown().single{it.name==descriptor.identitySha256+".bin"}
        val scoreFile=custody.walkTopDown().single{it.name==scoreArchive.identitySha256+".bin"}
        assertEquals(2,custody.walkTopDown().count{it.name.endsWith(".bin")})
        assertArrayEquals(originalCommit+originalStatus,statusFile.readBytes())
        assertEquals(108L+8L*grid,scoreFile.length())
        assertTrue(checkpoint.deleteRecursively())
        assertEquals(descriptor,HunterFileSpectrum.verifyCompletedWindowStatusArchive(
            custody,key,grid,HunterBlsResolution.STANDARD,ordered,status))
        assertEquals(scoreArchive,HunterFileSpectrum.verifyCompletedOrderArchive(
            custody,key,grid,HunterBlsResolution.STANDARD,ordered))
        // Same address, manifest and score bytes, but forged ordinal proof.
        // Standalone status reopening must also verify the full score seal.
        assertThrows(java.io.IOException::class.java){HunterFileSpectrum.verifyCompletedWindowStatusArchive(
            custody,key,grid,HunterBlsResolution.STANDARD,ordered.copy(ordinalScoreSha256="0".repeat(64)),status)}
        val exactStatus=statusFile.readBytes()
        java.io.RandomAccessFile(statusFile,"rw").use{r->r.seek(104+16_384L);val b=r.read();r.seek(104+16_384L);r.write(b xor 1)}
        assertThrows(java.io.IOException::class.java){HunterFileSpectrum.verifyCompletedWindowStatusArchive(
            custody,key,grid,HunterBlsResolution.STANDARD,ordered,status)}
        statusFile.writeBytes(exactStatus)
        val exactScore=scoreFile.readBytes()
        java.io.RandomAccessFile(scoreFile,"rw").use{r->r.seek(108+8L);val b=r.read();r.seek(108+8L);r.write(b xor 1)}
        assertThrows(java.io.IOException::class.java){HunterFileSpectrum.verifyCompletedWindowStatusArchive(
            custody,key,grid,HunterBlsResolution.STANDARD,ordered,status)}
        scoreFile.writeBytes(exactScore)
        assertEquals(descriptor,HunterFileSpectrum.verifyCompletedWindowStatusArchive(
            custody,key,grid,HunterBlsResolution.STANDARD,ordered,status))
        assertTrue(statusFile.delete())
        assertThrows(java.io.IOException::class.java){HunterFileSpectrum.verifyCompletedWindowStatusArchive(
            custody,key,grid,HunterBlsResolution.STANDARD,ordered,status)}
        // Loss of the status archive cannot rewrite or invalidate the
        // separately retained, still descriptive raw-score words.
        assertEquals(scoreArchive,HunterFileSpectrum.verifyCompletedOrderArchive(
            custody,key,grid,HunterBlsResolution.STANDARD,ordered))
    }
}

package com.synthesis.engine.xilon

import com.synthesis.domain.model.exoplanet.PointLensMagnification

import kotlin.math.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.DigestOutputStream
import java.security.MessageDigest

/** Rectilinear point-source point-lens model; no parallax, finite source or mass inference. */
internal object RomanPointLens {
    data class Sample(val day: Double, val flux: Double, val error: Double)
    data class Fit(val peakDay: Double, val einsteinDays: Double, val impact: Double,
                   val source: Double, val blend: Double, val chi2: Double, val flatChi2: Double)
    data class Residual(val day: Double, val observedFlux: Double, val sigma: Double,
                        val fittedFlux: Double, val normalizedResidual: Double)

    enum class Review { POINT_MODEL_ONLY, SHORT_TIMESCALE_NEEDS_INDEPENDENT_HOST_REVIEW }

    /** 0.1 day is a triage range, not a population boundary or mass determination. */
    fun review(fit: Fit): Review = if (fit.einsteinDays < 0.1)
        Review.SHORT_TIMESCALE_NEEDS_INDEPENDENT_HOST_REVIEW else Review.POINT_MODEL_ONLY

    fun residuals(points: List<Sample>, fit: Fit): List<Residual> = points.sortedBy { it.day }.map { sample ->
        val u = hypot(fit.impact, (sample.day - fit.peakDay) / fit.einsteinDays)
        val a = if (u == Double.POSITIVE_INFINITY) 1.0 else magnification(u)
        val model = fit.source * a + fit.blend
        require(model.isFinite() && sample.error.isFinite() && sample.error > 0 && sample.flux.isFinite())
        Residual(sample.day, sample.flux, sample.error, model, (sample.flux - model) / sample.error)
    }

    fun magnification(u: Double): Double = PointLensMagnification.amplification(u)

    /** Bounded grid + local refinement, not a certificate of a global optimum.
     * Times in one time system; calibrated total flux/errors in common units for one instrument/band.
     * Gaussian independent errors assumed for relative chi-square, not for FAP. */
    fun fit(points: List<Sample>, minDays: Double, maxDays: Double,
            checkpoint: File? = null, checkActive: () -> Unit = {}): Fit? {
        require(points.size >= 12 && minDays.isFinite() && maxDays.isFinite() &&
            minDays > 0 && maxDays > minDays)
        var ordered = true
        var previous = Double.NEGATIVE_INFINITY
        var errorScale = Double.POSITIVE_INFINITY
        points.forEachIndexed { index, sample ->
            if ((index and 1023) == 0) checkActive()
            require(sample.day.isFinite() && sample.flux.isFinite() &&
                sample.error.isFinite() && sample.error > 0.0)
            if (sample.day <= previous) ordered = false
            previous = sample.day
            errorScale = min(errorScale, sample.error)
        }
        // Already ordered time series need no copy. Only a reordering of the input
        // is performed otherwise; no decimation or missing data replacement.
        val rows = if (ordered) points else points.sortedBy { it.day }
        val high = java.util.PriorityQueue<IndexedValue<Sample>>(
            compareBy<IndexedValue<Sample>> { it.value.flux }.thenByDescending { it.index })
        var sw = 0.0
        var weightedFlux = 0.0
        // Common positive scaling leaves the weighted linear optimum unchanged.
        // Using the smallest sigma keeps the largest regression weight exactly one.
        fun weight(row: Sample): Double {
            val relative = errorScale / row.error
            return relative * relative
        }
        fun chiTerm(residual: Double, sigma: Double): Double {
            val standardized = residual / sigma
            return standardized * standardized
        }
        previous = Double.NEGATIVE_INFINITY
        rows.forEachIndexed { i, row ->
            if ((i and 1023) == 0) checkActive()
            require(previous < row.day)
            previous = row.day
            val w = weight(row)
            sw += w
            weightedFlux += w * row.flux
            if (high.size < 12 || java.lang.Double.compare(row.flux, high.peek().value.flux) > 0) {
                if (high.size == 12) high.remove()
                high.add(IndexedValue(i, row))
            }
        }
        val first = rows.first().day; val last = rows.last().day
        require((last-first).isFinite() && sw.isFinite() && sw > 0)
        val mean = weightedFlux / sw
        var flat = 0.0
        rows.forEachIndexed { i, row ->
            if ((i and 1023) == 0) checkActive()
            flat += chiTerm(row.flux - mean, row.error)
        }
        require(flat.isFinite() && mean.isFinite())
        if (flat == 0.0) return null
        fun evaluate(t: Double, te: Double, u: Double): Fit? {
            if (t <= first || t >= last || te !in minDays..maxDays || u !in 0.001..3.0) return null
            fun model(day: Double): Double {
                val x = hypot(u, (day - t) / te)
                return if (x.isInfinite()) 1.0 else magnification(x)
            }
            // Stream the same calibrated rows through three passes. Recompute the
            // model rather than retaining O(n) per-candidate magnifications.
            var sa = 0.0
            rows.forEachIndexed { i, row ->
                if ((i and 1023) == 0) checkActive()
                sa += weight(row) * model(row.day)
            }
            val ma = sa / sw
            var sxx = 0.0; var sxy = 0.0
            rows.forEachIndexed { i, row ->
                if ((i and 1023) == 0) checkActive()
                val x = model(row.day) - ma
                val w = weight(row)
                sxx += w * x * x
                sxy += w * x * (row.flux - mean)
            }
            if(sxx<=0.0) return null
            val freeSource = sxy / sxx
            val freeBlend = mean - freeSource * ma
            if (!freeBlend.isFinite()) return null
            val blend = max(0.0, freeBlend)
            // Calibrated total flux: if the unconstrained optimum has negative
            // blend, solve the weighted slope through the origin at blend=0.
            val fs = if (freeBlend >= 0.0) freeSource
                else (sxy + sw * ma * mean) / (sxx + sw * ma * ma)
            if (!(fs > 0) || !fs.isFinite()) return null
            var chi = 0.0
            rows.forEachIndexed { i, row ->
                if ((i and 1023) == 0) checkActive()
                chi += chiTerm(row.flux - (fs * model(row.day) + blend), row.error)
            }
            return if(chi.isFinite() && chi<flat) Fit(t,te,u,fs,blend,chi,flat) else null
        }
        var best:Fit?=null
        fun tryFit(t:Double,te:Double,u:Double) {
            checkActive()
            val f=evaluate(t,te,u) ?: return
            if (f.chi2 < (best?.chi2 ?: Double.POSITIVE_INFINITY)) best=f
        }
        val peaks=(high.sortedWith(compareByDescending<IndexedValue<Sample>> { it.value.flux }.thenBy { it.index }).map { it.value.day } +
            (1..16).map { first+(last-first)*it/17.0 }).distinct()
        val logMin = ln(minDays); val logMax = ln(maxDays)
        val impacts = listOf(.02, .07, .15, .3, .5, .75, 1.0, 1.4, 2.0)
        val perPeak = 25 * impacts.size
        val coarse = peaks.size * perPeak
        val key = checkpoint?.let { fingerprint(rows, minDays, maxDays, checkActive) }
        val state = if (checkpoint != null && key != null)
            readCheckpoint(checkpoint, key, coarse)?.takeIf {
                // Byte integrity alone does not establish that the saved optimum
                // is a fit of these measurements. Refit its one trial on resume.
                it.best?.let { b -> evaluate(b.peakDay, b.einsteinDays, b.impact) == b } ?: true
            } else null
        best = state?.best
        fun save(cursor: Int, refinement: Int) {
            if (checkpoint != null && key != null)
                saveCheckpoint(checkpoint, key, Checkpoint(cursor, refinement, best))
        }
        for (cursor in (state?.coarse ?: 0) until coarse) {
            val t = peaks[cursor / perPeak]
            val i = cursor % perPeak / impacts.size
            tryFit(t, exp(logMin + (logMax - logMin) * i / 24), impacts[cursor % impacts.size])
            if ((cursor + 1) % 16 == 0 || cursor + 1 == coarse) save(cursor + 1, 0)
        }
        for (i in (state?.refinement ?: 0) until 32) {
            val b = best ?: return null
            val factor=0.87.pow(i)
            for (p in -1..1) for (q in -1..1) for (r in -1..1)
                tryFit(b.peakDay+p*b.einsteinDays*.25*factor,
                    b.einsteinDays*exp(q*.3*factor), b.impact*exp(r*.3*factor))
            save(coarse, i + 1)
        }
        return best
    }

    private data class Checkpoint(val coarse: Int, val refinement: Int, val best: Fit?)
    private const val JOURNAL = "roman-point-lens-pspl-journal-v3"

    private fun fingerprint(rows: List<Sample>, minDays: Double, maxDays: Double,
                            checkActive: () -> Unit): ByteArray {
        val hash = MessageDigest.getInstance("SHA-256")
        // The JVM/Android implementation may round transcendental operations
        // differently; bind a journal to its numerical runtime.
        DataOutputStream(DigestOutputStream(object : OutputStream() {
            override fun write(b: Int) = Unit
            override fun write(b: ByteArray, off: Int, len: Int) = Unit
        }, hash)).use { out ->
            out.writeUTF(JOURNAL)
            out.writeUTF(System.getProperty("java.vm.name", "unknown"))
            out.writeUTF(System.getProperty("java.runtime.version", "unknown"))
            out.writeUTF(System.getProperty("os.arch", "unknown"))
            out.writeInt(rows.size)
            out.writeDouble(minDays); out.writeDouble(maxDays)
            rows.forEachIndexed { index, sample ->
                if ((index and 1023) == 0) checkActive()
                out.writeDouble(sample.day); out.writeDouble(sample.flux); out.writeDouble(sample.error)
            }
        }
        return hash.digest()
    }

    private fun readCheckpoint(file: File, key: ByteArray, coarse: Int): Checkpoint? {
        // Private local files only. Reject tampered/truncated data and never
        // reinterpret an old checkpoint for a different product or interval.
        if (file.length() !in 73..129) return null
        return try {
            val bytes = file.readBytes()
            if (bytes.size !in 73..129) return null
            val body = bytes.copyOfRange(0, bytes.size - 32)
            val actual = MessageDigest.getInstance("SHA-256").digest(body)
            if (!MessageDigest.isEqual(bytes.copyOfRange(body.size, bytes.size), actual)) return null
            DataInputStream(ByteArrayInputStream(body)).use { input ->
                if (!MessageDigest.isEqual(ByteArray(32).also(input::readFully), key)) return null
                val cursor = input.readInt(); val refinement = input.readInt()
                if (cursor !in 0..coarse || refinement !in 0..32 ||
                    (cursor < coarse && (refinement != 0 || cursor % 16 != 0))) return null
                val b = if (input.readBoolean()) {
                    val v = DoubleArray(7) { input.readDouble() }
                    if (v.any { !it.isFinite() } || v[2] !in 0.001..3.0 ||
                        v[3] <= 0.0 || v[4] < 0.0 || v[5] < 0.0 || v[5] >= v[6]) return null
                    Fit(v[0], v[1], v[2], v[3], v[4], v[5], v[6])
                } else null
                if (input.available() != 0 || (refinement > 0 && b == null)) return null
                Checkpoint(cursor, refinement, b)
            }
        } catch (_: IOException) { null }
    }

    private fun saveCheckpoint(file: File, key: ByteArray, state: Checkpoint) {
        val buffer = ByteArrayOutputStream(97)
        DataOutputStream(buffer).use { out ->
            out.write(key)
            out.writeInt(state.coarse); out.writeInt(state.refinement)
            val b = state.best
            out.writeBoolean(b != null)
            if (b != null) {
                out.writeDouble(b.peakDay); out.writeDouble(b.einsteinDays); out.writeDouble(b.impact)
                out.writeDouble(b.source); out.writeDouble(b.blend); out.writeDouble(b.chi2); out.writeDouble(b.flatChi2)
            }
        }
        val body = buffer.toByteArray()
        val path = file.absoluteFile
        val parent = checkNotNull(path.parentFile)
        if (!parent.mkdirs() && !parent.isDirectory) throw IOException("Cannot create PSPL checkpoint directory")
        val temporary = File.createTempFile("pspl-", ".partial", parent)
        try {
            FileOutputStream(temporary).use { out ->
                out.write(body)
                out.write(MessageDigest.getInstance("SHA-256").digest(body))
                out.fd.sync()
            }
            Files.move(temporary.toPath(), path.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { temporary.delete() }
    }
}

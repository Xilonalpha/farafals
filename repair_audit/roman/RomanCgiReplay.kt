package com.synthesis.engine.roman

import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.time.Instant

fun main(args: Array<String>) {
    require(args.size <= 1)
    val directory = Files.createTempDirectory("roman-cgi-replay").toFile()
    try {
        val live = if (args.isEmpty()) RomanCgiDownload.load(directory) else RomanCgiVerifiedCache.loadFile(
            directory, RomanCgiDownload.product, RomanCgiDownload.productBytes,
            { output -> File(args.single()).inputStream().use { it.copyTo(output) } }, RomanCgiDownload::verifiedImage, Instant::now
        )
        val cgi = live.image
        check(live.locality == "LIVE" && cgi.width == 1024 && cgi.height == 1024 &&
            cgi.hdu == 1 && cgi.unit == "photoelectron")
        val finite = cgi.pixels.count { it.isFinite() }
        check(finite == 1_047_395 && cgi.sha256 == RomanCgiDownload.sha256)
        val quality = checkNotNull(cgi.auxiliaryAudit)
        check(quality.qualityCodes == mapOf(0 to 1_047_395, 34 to 20, 130 to 1_000, 162 to 161))
        check(quality.finiteScience == 1_047_395 && quality.finitePositiveCombinedError == 1_048_576)
        check(quality.finiteScienceWithZeroQualityAndPositiveError == 1_047_395 &&
            quality.scienceFinitenessQualityDisagreements == 0 && quality.finiteBiasEntries == 1_024)
        println("OBSERVED_CGI_L2B_AUXILIARY sha256=${cgi.sha256} dq=${quality.qualityCodes} " +
            "finitePositiveError=${quality.finitePositiveCombinedError} " +
            "finiteScienceZeroDqAndPositiveError=${quality.finiteScienceWithZeroQualityAndPositiveError} " +
            "scienceQualityDisagreements=${quality.scienceFinitenessQualityDisagreements} finiteBias=${quality.finiteBiasEntries} " +
            "scope=DETECTOR_PLANE_NOT_PSF_OR_CONTRAST")
        if (args.isNotEmpty()) {
            val forged = cgi.copy(pixels = cgi.pixels.copyOf().also { pixels ->
                val first = pixels.indexOfFirst(Double::isFinite)
                pixels[first] = Double.NaN   // Unchanged byte digest cannot authorize a different decoded image.
            })
            val error = runCatching {
                RomanCgiFitsPreview.auditPinnedL2bAuxiliary(RomanFitsSource.file(File(args.single())), forged)
            }.exceptionOrNull()
            check(error?.message == "Preview pixels do not match the pinned SCI payload")
            println("OBSERVED_CGI_FORGED_PREVIEW_REJECTED")
        }
        val cached = RomanCgiVerifiedCache.loadFile(
            directory, RomanCgiDownload.product, RomanCgiDownload.productBytes,
            { error("Offline replay unexpectedly called the network") },
            RomanCgiDownload::verifiedImage, Instant::now
        )
        check(cached.locality == "CACHE" && cached.retrievedUtc == live.retrievedUtc &&
            cached.image.sha256 == cgi.sha256 && cached.image.pixels.contentEquals(cgi.pixels) &&
            cached.image.auxiliaryAudit == quality)
        RandomAccessFile(directory.listFiles()!!.single(), "rw").use { file ->
            val last = file.length() - 1
            file.seek(last)
            val byte = file.readUnsignedByte()
            file.seek(last)
            file.write(byte xor 1)
        }
        check(runCatching {
            RomanCgiVerifiedCache.loadFile(
                directory, RomanCgiDownload.product, RomanCgiDownload.productBytes,
                { error("Offline – no verified replacement") },
                RomanCgiDownload::verifiedImage, Instant::now
            )
        }.exceptionOrNull()?.message == "Offline – no verified replacement")
        println("OBSERVED_CGI_PSF_REFERENCE_NOT_ANALYZED source=${RomanCgiDownload.publicUrl} " +
            "sha256=${cgi.sha256} date_obs=${cgi.dateObs} time_obs=${cgi.timeObs} unit=${cgi.unit} finite=$finite " +
            "utc=${live.retrievedUtc} live_verified=${args.isEmpty()} offline_cache_verified=true corrupt_cache_rejected=true")
    } finally { directory.deleteRecursively() }
}

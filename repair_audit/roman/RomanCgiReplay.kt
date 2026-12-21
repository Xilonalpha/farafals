package com.synthesis.engine.roman

import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.time.Instant

fun main(args: Array<String>) {
    require(args.size <= 1)
    val directory = Files.createTempDirectory("roman-cgi-replay").toFile()
    try {
        val live = if (args.isEmpty()) RomanCgiDownload.load(directory) else RomanCgiVerifiedCache.load(
            directory, RomanCgiDownload.product, RomanCgiDownload.productBytes,
            { File(args.single()).readBytes() }, RomanCgiDownload::verifiedImage, Instant::now
        )
        val cgi = live.image
        check(live.locality == "LIVE" && cgi.width == 1024 && cgi.height == 1024 &&
            cgi.hdu == 1 && cgi.unit == "photoelectron")
        val finite = cgi.pixels.count { it.isFinite() }
        check(finite == 1_047_395 && cgi.sha256 == RomanCgiDownload.sha256)
        val cached = RomanCgiVerifiedCache.load(
            directory, RomanCgiDownload.product, RomanCgiDownload.productBytes,
            { error("Offline replay unexpectedly called the network") },
            RomanCgiDownload::verifiedImage, Instant::now
        )
        check(cached.locality == "CACHE" && cached.retrievedUtc == live.retrievedUtc &&
            cached.image.sha256 == cgi.sha256 && cached.image.pixels.contentEquals(cgi.pixels))
        RandomAccessFile(directory.listFiles()!!.single(), "rw").use { file ->
            val last = file.length() - 1
            file.seek(last)
            val byte = file.readUnsignedByte()
            file.seek(last)
            file.write(byte xor 1)
        }
        check(runCatching {
            RomanCgiVerifiedCache.load(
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

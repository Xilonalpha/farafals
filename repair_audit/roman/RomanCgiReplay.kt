package com.synthesis.engine.roman

fun main() {
    val cgi = RomanCgiDownload.fetch()
    check(cgi.width == 1024 && cgi.height == 1024 && cgi.hdu == 1 && cgi.unit == "photoelectron")
    val finite = cgi.pixels.count { it.isFinite() }
    check(finite > 0 && cgi.sha256 == RomanCgiDownload.sha256)
    println("OBSERVED_CGI_PSF_REFERENCE_NOT_ANALYZED source=${RomanCgiDownload.publicUrl} " +
        "sha256=${cgi.sha256} date_obs=${cgi.dateObs} time_obs=${cgi.timeObs} unit=${cgi.unit} finite=$finite")
}

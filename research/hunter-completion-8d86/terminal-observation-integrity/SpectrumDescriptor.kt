package com.synthesis.engine.xilon
import java.security.MessageDigest
class HunterFileSpectrum {
    data class CompletedOrderEvidence(val evaluatedOrdinals: Int,
        val spectrumBytesSha256: String, val ordinalScoreSha256: String,
        val commitManifestSha256: String, val firstMaximumOrdinal: Int,
        val rawMaximumSignalResidue: Double)
    data class CompletedOrderArchive(val identitySha256: String, val bytes: Long)
    companion object{
        private fun archiveHex(bytes:ByteArray)=bytes.joinToString(""){"%02x".format(it)}
        private fun archiveSha(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes)
        fun archiveDescriptor(evidence:CompletedOrderEvidence):CompletedOrderArchive {
            require(evidence.evaluatedOrdinals>=2 && listOf(evidence.commitManifestSha256,
                evidence.spectrumBytesSha256,evidence.ordinalScoreSha256).all{it.matches(Regex("[0-9a-f]{64}"))})
            val id=archiveHex(archiveSha(("HUNTER_BLS_RETAINED_RAW_V1\n"+
                evidence.commitManifestSha256+"\n"+evidence.spectrumBytesSha256).toByteArray(Charsets.UTF_8)))
            return CompletedOrderArchive(id,108L+8L*evidence.evaluatedOrdinals)
        }
    }
}

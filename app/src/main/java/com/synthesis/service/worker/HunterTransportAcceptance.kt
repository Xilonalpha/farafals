package com.synthesis.service.worker

import okhttp3.Call

/** In-process instrumentation only. The runner consults this hook exclusively in debug builds. */
internal object HunterTransportAcceptance {
    @Volatile
    var afterChunk: ((HunterDownloadProduct, Call, Long, Long?) -> Unit)? = null
}

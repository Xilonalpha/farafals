package com.synthesis.service.worker

import okhttp3.Call

/** In-process instrumentation only. The runner consults this hook exclusively in debug builds. */
internal object HunterTransportAcceptance {
    @Volatile
    var afterChunk: ((HunterDownloadProduct, Call, Long, Long?) -> Unit)? = null
    /** Suspend the real debug worker at the durable cursor boundary, so an
     * external process kill can exercise recovery without mocking science. */
    @Volatile
    var afterTargetCursorCommit: (suspend (Long, String) -> Unit)? = null
}

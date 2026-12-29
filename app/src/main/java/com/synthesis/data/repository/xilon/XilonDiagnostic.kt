package com.synthesis.data.repository.xilon

import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import android.database.sqlite.SQLiteReadOnlyDatabaseException
import android.util.Log
import com.google.gson.JsonParseException
import java.io.IOException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException

internal enum class XilonStage {
    BROWSE, MAST_TCE, MAST_DV_HEADER, MAST_PHOTOMETRY, MAST_RESULT,
    NASA_CONFIRMED, NASA_TOI, NASA_HOST_ALIAS, NASA_HOST_PROPERTIES,
    GAIA_PROPERTIES, MAST_TIC,
}

internal object XilonDiagnostic {
    fun code(stage: XilonStage, error: Exception): String {
        if (error is CancellationException) throw error
        val category = when (error) {
            is SQLiteFullException -> "STORAGE_FULL"
            is SQLiteReadOnlyDatabaseException -> "STORAGE_READ_ONLY"
            is SQLiteDatabaseCorruptException -> "DATABASE_CORRUPT"
            is SQLiteException -> "DATABASE"
            is SocketTimeoutException -> "NETWORK_TIMEOUT"
            is SSLException -> "NETWORK_TLS"
            is HttpException -> "HTTP"
            is JsonParseException -> "RESPONSE_PARSE"
            is IOException -> "IO"
            is IllegalArgumentException -> "VALIDATION"
            is IllegalStateException -> "STATE"
            else -> "UNEXPECTED"
        }
        // Never derive loggable text from messages, URLs, payloads, or cause chains.
        return "XILON_${stage.name}_$category"
    }

    fun record(stage: XilonStage, error: Exception): String =
        code(stage, error).also { Log.w("XilonRepository", it) }
}

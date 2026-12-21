package com.synthesis.data.repository.terra

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.synthesis.domain.model.terra.TerraFeed
import com.synthesis.domain.model.terra.TerraFeedOrigin
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.security.MessageDigest

internal class TerraFeedFiles(private val directory:File) {
    private val gson=Gson()
    private fun digest(key:String,payload:JsonObject):String {
        val content = "terra-feed-v2\n$key\n$payload".toByteArray(Charsets.UTF_8)
        return MessageDigest.getInstance("SHA-256").digest(content).joinToString("") {
            (it.toInt() and 0xff).toString(16).padStart(2,'0')
        }
    }

    private fun path(key:String):File {
        require(key.matches(Regex("[a-z]+")))
        return File(directory,"$key.json")
    }

    fun <T:Any> read(key:String,type:Class<T>,now:Instant):TerraFeed<T>? = runCatching {
        val file=path(key)
        require(file.isFile && file.length() in 1..(8L*1024*1024))
        val json=file.reader(Charsets.UTF_8).use { gson.fromJson(it,JsonObject::class.java) }
        val payload=checkNotNull(json["payload"].obj())
        require(json["sha256"].string() == digest(key,payload))
        val stamp=checkNotNull(utcTime(payload["acquired"].string()))
        require(stamp<=now)
        val data=checkNotNull(gson.fromJson(payload["data"],type))
        TerraFeed(data,TerraFeedOrigin.CACHE,stamp.toString())
    }.getOrNull()

    fun write(key:String,data:Any,acquired:Instant) {
        val file=path(key)
        check(directory.isDirectory || directory.mkdirs() || directory.isDirectory)
        val payload=JsonObject().apply { addProperty("acquired",acquired.toString()); add("data",gson.toJsonTree(data)) }
        val content=JsonObject().apply { add("payload",payload); addProperty("sha256",digest(key,payload)) }
        val tmp=File.createTempFile("verified-", ".pending", directory)
        try {
            FileOutputStream(tmp).use { stream ->
                val writer=stream.writer(Charsets.UTF_8).buffered()
                gson.toJson(content,writer);writer.flush();stream.fd.sync()
            }
            require(tmp.length()<=8L*1024*1024)
            Files.move(tmp.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
        } finally { tmp.delete() }
    }
}

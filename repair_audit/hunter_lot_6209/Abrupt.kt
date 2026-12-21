package com.synthesis.service.worker
import java.io.File
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
fun main(args:Array<String>) = runBlocking {
 val client=OkHttpClient.Builder().build()
 try {
  val result=HunterResumableTransport(client,File(args[0])).download(args[1],Int.MAX_VALUE,
   { n,_ -> if(n>0) println("BYTES=$n") },asFile=true) as HunterResumableTransport.Result.FileData
  result.use { println("FINAL=${it.length} ${it.sha256}") }
 } finally { client.dispatcher.executorService.shutdown();client.connectionPool.evictAll() }
}

package com.synthesis.service.worker
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
fun main(args:Array<String>)=runBlocking {
 val dir=File(args[0])
 for((sector,hash) in listOf(97 to "5302154092858f40f99833f3c2af5d161e956649787fc24db3007b87e1dd7344",
                            98 to "cf74aecffe43df81b9c4ac7dab1ec70be65ff24741c8f66910987ef0c427c1b9")){
  val alias=File(dir,if(sector==97)"stdatu.stsci.edu.sh" else "stdatu.stsci.edu-98.sh")
  val expected=HunterMastArchiveRoute.indexUrls(sector)
  val attempts=mutableListOf<String>()
  val match=HunterMastArchiveRoute.fetchIndex(sector) { url->
   attempts+=url
   if(url==expected.first()) throw HunterResumableTransport.Http(503,null)
   check(url==expected.last()); alias
  }
  check(attempts==expected)
  val cacheDir=Files.createTempDirectory("index-mirror").toFile()
  try {
   val cache=HunterMastIndexCache(cacheDir)
   val parsed=cache.downloaded(sector,match.value,hash,match.sourceUrl){}
   check(parsed.products.size==if(sector==97) 13000 else 12992)
   cache.store(sector,match.value,parsed){}
   check(parsed==HunterMastIndexCache(cacheDir).cached(sector){})
   println("$sector\t${parsed.products.size}\t${parsed.size}\t${parsed.sha}\t${parsed.sourceUrl}\tVALIDATED_REOPEN")
  } finally {cacheDir.deleteRecursively()}
 }
}

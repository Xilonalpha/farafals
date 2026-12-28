"""Re-use the pinned public-only Android host and its FITS-only interceptor."""
from pathlib import Path
import sys,hashlib
source=Path('research/hunter-completion-8d86/AndroidPair.kt')
if hashlib.sha256(source.read_bytes()).hexdigest()!='18de5f4bcdee924a43a9db63848c7a0d677463e85f6322c6d2cfb40b9573b791':
    raise ValueError('host source changed')
s=source.read_text().split('        val capture=open(false)')[0]
s=s.replace('class AndroidPair','class Restart').replace('import android.app.Application','''import android.app.Application
import android.content.Context
import androidx.work.*
import org.robolectric.Shadows.shadowOf
import android.os.Looper
import java.util.concurrent.TimeUnit

class DevelopmentOnly(app:Context,p:WorkerParameters,val runPair:suspend ()->Unit):CoroutineWorker(app,p){
    override suspend fun doWork():Result {
        runPair()
        return Result.success()
    }
}''')
s=s.replace('val base=app.noBackupFilesDir','''val mode=checkNotNull(System.getProperty("pair.mode"))
        check(mode in setOf("stop","resume","continuous"))
        val base=File(checkNotNull(System.getProperty("pair.persist"))).canonicalFile
        check(if(mode=="resume")base.isDirectory else base.mkdir())
        val host=object:android.content.ContextWrapper(app){
            override fun getNoBackupFilesDir()=base
        }''').replace('HunterSurveyRunner(app,','HunterSurveyRunner(host,')
s+='''
        val marker=File(base.parentFile,base.name+".sealed")
        val pid=java.lang.ProcessHandle.current().pid()
        fun sealed():List<String> = File(base,"public-trials-"+plan).walkTopDown()
            .filter { it.isFile && it.parentFile?.name=="0-native-pair-v1" }
            .map { it.relativeTo(base).path+" "+hash(it.readBytes())+" "+it.lastModified() }.sorted().toList()
        fun verify(){
            val audit=marker.readLines()
            check(audit[0].toLong()!=pid && audit.size>=2 && audit.drop(1)==sealed().filter { path ->
                audit.drop(1).any { it.substringBefore(" ")==path.substringBefore(" ") }
            })
        }
        val error=java.util.concurrent.atomic.AtomicReference<Throwable>()
        val callback:suspend ()->Unit={
            try {
                if(mode=="resume")verify()
                val capture=open(mode=="resume")
                val result=try {
                    runner().replayPublicDevelopment(pair,capture,plan){ folder ->
                        if(mode=="stop" && folder.listFiles()?.any { it.name.startsWith("alternatives-") &&
                            File(it,"0-native-pair-v1/0-research-a.json").isFile }==true) {
                            val keep=sealed()
                            check(keep.any{it.contains("0-research-a.json")})
                            check(marker.createNewFile())
                            marker.outputStream().use { it.write((listOf(pid.toString())+keep).joinToString("\\n").toByteArray()); it.fd.sync() }
                            println("HALT_AFTER_JNI_A files="+keep.size+" pid="+pid)
                            System.out.flush()
                            Runtime.getRuntime().halt(73)
                        }
                        false
                    }
                } catch(e:java.lang.reflect.UndeclaredThrowableException) {
                    if(pair.tic!=388104525L || e.cause !is IOException ||
                        e.cause?.message!="Service unavailable in offline replay: queryToiTable")throw e
                    JSONObject().put("tic",pair.tic).put("plan",plan).put("status","UNRESOLVED_NASA_TOI")
                        .put("promotion",false).put("fullWorker",false).put("fap",JSONObject.NULL)
                }
                check(mode!="stop" && calls==selected.map { it[2] })
                if(mode=="resume")verify()
                check(result.getString("status")==if(pair.tic==388104525L)"UNRESOLVED_NASA_TOI" else "A_BELOW_THRESHOLD")
                open(true).requireOpenCapture()
                File(out,"decision.json").writeText(result.toString())
                println("DECISION="+result.getString("status")+" pid="+pid)
            }catch(t:Throwable){ error.set(t); throw t }
        }
        val factory=object:WorkerFactory(){
            override fun createWorker(c:Context,name:String,p:WorkerParameters):ListenableWorker? {
                check(name==DevelopmentOnly::class.java.name)
                return DevelopmentOnly(c,p,callback)
            }
        }
        // No APK resources on this host. Bind the WorkManager in-memory test boolean to a checked true resource.
        val res=app.resources
        androidx.work.R.bool.workmanager_test_configuration=run {
            (1..4096).map { 0x01110000+it }.first { k -> runCatching { res.getResourceTypeName(k)=="bool" && res.getBoolean(k) }.getOrDefault(false) }
        }
        WorkManager.initialize(app,Configuration.Builder().setWorkerFactory(factory).build())
        val manager=WorkManager.getInstance(app)
        val work=OneTimeWorkRequest.Builder(DevelopmentOnly::class.java).build()
        manager.enqueueUniqueWork("public-replay-"+plan,ExistingWorkPolicy.KEEP,work).result.get(30,TimeUnit.SECONDS)
        val start=System.nanoTime()
        while(true){
            shadowOf(Looper.getMainLooper()).idle()
            error.get()?.let{throw it}
            val info=manager.getWorkInfoById(work.id).get(30,TimeUnit.SECONDS)
            if(info!=null && info.state.isFinished){
                check(info.state==WorkInfo.State.SUCCEEDED)
                println("WORKMANAGER="+info.state+" "+work.id)
                break
            }
            check(System.nanoTime()-start<180000000000L)
            Thread.sleep(25)
        }
    }
}
'''
Path(sys.argv[1]).write_text(s)

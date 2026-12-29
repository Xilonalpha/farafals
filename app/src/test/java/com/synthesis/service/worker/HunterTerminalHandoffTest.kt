package com.synthesis.service.worker

import java.io.File
import java.io.IOException
import java.lang.reflect.InvocationTargetException
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Filesystem and identity tests only, using synthetic non-photometric bytes.
 * No science engine or Android WorkManager validity is implied. */
class HunterTerminalHandoffTest {
    @Rule @JvmField val folder=TemporaryFolder()
    private val plan="a".repeat(64)
    private val precommit="b".repeat(64)
    private val clazz=HunterResearchCustodyCapture::class.java
    private fun capture(root:File,reopen:Boolean=false,planHash:String=plan,cap:Long=1048576):HunterResearchCustodyCapture {
        // Instantiate the exact custody code without requiring a real JNI ABI.
        // Its public resumable factory's native ABI verification is tested separately.
        val ctor=clazz.getDeclaredConstructor(Long::class.javaPrimitiveType,File::class.java,
            Long::class.javaPrimitiveType,String::class.java,String::class.java,Boolean::class.javaPrimitiveType)
        ctor.isAccessible=true
        val out=ctor.newInstance(123L,root,cap,"e".repeat(64),planHash,reopen)
        val f=clazz.getDeclaredMethod(if(reopen)"restoreIndex" else "publishIndex")
        f.isAccessible=true
        f.invoke(out)
        return out
    }
    private fun copy(c:HunterResearchCustodyCapture,src:File,rel:String,verified:Boolean,expected:String?=null) {
        val f=clazz.getDeclaredMethod("recordCopy",File::class.java,String::class.java,String::class.java,
            java.lang.Long::class.java,kotlin.jvm.functions.Function0::class.java,Boolean::class.javaPrimitiveType)
        f.isAccessible=true
        val active:()->Unit={}
        try { f.invoke(c,src,rel,expected,null,active,verified) }
        catch(e:InvocationTargetException){throw checkNotNull(e.cause)}
    }
    private fun root(name:String="hunter-replay-test")=File(folder.root,name)
    private fun src()=folder.newFile().also{it.writeBytes(byteArrayOf(19,1,7,3,44))}
    private fun expectIO(action:()->Unit) {
        try {action();fail("Expected IOException")} catch(_:IOException){}
    }
    private fun marker(c:HunterResearchCustodyCapture,source:String="roster",campaign:String="C",pair:String="P",
                       commit:String=precommit)=c.terminalHandoffIdentity(123,campaign,pair,source,commit)
    @Test fun markerBindsScopeAndSurvivesFreshProcessObject() {
        val r=root()
        val a=capture(r);val m=marker(a)
        assertTrue(m.matches(Regex("[0-9a-f]{64}")))
        assertEquals(m,marker(capture(r,true)))
        assertNotEquals(m,marker(a,source="other"))
        assertNotEquals(m,marker(a,campaign="other"))
        assertNotEquals(m,marker(a,pair="other"))
        assertNotEquals(m,marker(a,commit="c".repeat(64)))
        assertNotEquals(m,marker(capture(root("hunter-replay-other"))))
        assertNotEquals(m,marker(capture(root("hunter-replay-plan"),planHash="d".repeat(64))))
        expectIO{a.terminalHandoffIdentity(124,"C","P","roster",precommit)}
        expectIO{marker(a,commit="short")}
    }
    @Test fun interruptedTerminalCopyCanReopenOnlyExactBytes() {
        val r=root();val source=src();val rel="ordered-grid-v1/aa/receipt.bin"
        val first=capture(r)
        copy(first,source,rel,true)
        val dest=File(r,rel);val mtime=dest.lastModified()
        // The atomic copy is complete but the index still contains input-stage files only.
        val resumed=capture(r,true)
        copy(resumed,source,rel,true)
        assertArrayEquals(source.readBytes(),dest.readBytes())
        assertEquals(mtime,dest.lastModified())
        // A second call verifies the original source again.
        source.writeBytes(byteArrayOf(19,1,7,3,45))
        expectIO{copy(resumed,source,rel,true)}
        assertArrayEquals(byteArrayOf(19,1,7,3,44),dest.readBytes())
    }
    @Test fun wrongDestinationAndUnboundCopyAreRejected() {
        val r=root();val source=src();val rel="reviews/aa/receipt.json"
        copy(capture(r),source,rel,true)
        val resumed=capture(r,true)
        expectIO{copy(resumed,source,rel,false)}
        val dest=File(r,rel);dest.writeText("corrupted")
        expectIO{copy(resumed,source,rel,true)}
        assertEquals("corrupted",dest.readText())
    }
    @Test fun contentHashIsRequiredWhenKnown() {
        val r=root();val source=src();val rel="reviews/aa/receipt.json"
        copy(capture(r),source,rel,true)
        expectIO{copy(capture(r,true),source,rel,true,"f".repeat(64))}
    }
    @Test fun manifestDoesNotBecomeTrustedOnReopen() {
        val r=root();capture(r)
        File(r,"manifest.json").writeText("unverified")
        val resumed=capture(r,true)
        assertTrue(resumed.hasTerminalManifest())
        expectIO{resumed.requireOpenCapture()}
        resumed.requireOpenCapture(allowTerminalRecovery=true)
        expectIO{resumed.captureTerminal("""{"tic":124,"event":"CURSOR_COMMITTED"}""".toByteArray(),folder.root,folder.root)}
        assertEquals("unverified",File(r,"manifest.json").readText())
        assertNotNull(resumed.failure)
    }
    @Test fun terminalSymlinkIsRejected() {
        val r=root();val source=src();val rel="reviews/aa/receipt.json"
        val c=capture(r);val dest=File(r,rel);dest.parentFile.mkdirs()
        Files.createSymbolicLink(dest.toPath(),source.toPath())
        expectIO{copy(c,source,rel,true)}
        assertTrue(Files.isSymbolicLink(dest.toPath()))
        assertArrayEquals(byteArrayOf(19,1,7,3,44),source.readBytes())
    }
}

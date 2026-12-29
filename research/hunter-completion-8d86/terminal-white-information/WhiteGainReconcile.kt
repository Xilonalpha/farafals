/** Research arithmetic only. Not a calibrated score, detector, app feature or FAP. */
import java.io.File
import java.security.MessageDigest
import kotlin.math.*

private fun sha(b: ByteArray)=MessageDigest.getInstance("SHA-256").digest(b).joinToString(""){"%02x".format(it)}
private fun near(a:Double,b:Double,tol:Double=4e-11)=a.isFinite()&&b.isFinite()&&abs(a-b)<=tol*max(max(abs(a),abs(b)),1e-300)
private fun gain(kind:String,raw:Double,w:Double,depth:Double?,error:Double?,snr:Double?):Double {
    require(raw.isFinite()&&raw>=0&&w.isFinite()&&w>0)
    return when(kind) {
        "KOTLIN_TWO_LEVEL" -> {
            require(depth==null&&error==null&&snr==null)
            (raw*raw*w).also{require(it.isFinite())}
        }
        "NATIVE_TWO_LEVEL" -> {
            require(depth!=null&&error!=null&&snr!=null&&depth.isFinite()&&depth>0&&error.isFinite()&&error>0&&snr.isFinite()&&snr>0)
            require(near(depth/error,snr))
            val wi=2*raw/(depth*depth)
            require(wi.isFinite()&&wi>0&&wi<w)
            val wo=w-wi
            require(near(sqrt(1/wi+1/wo),error))
            val q=snr*snr
            require(near(q,depth*depth*wi*wo/w))
            q
        }
        "COHERENT_SEPARATE_BASELINES" -> {
            require(depth==null&&error==null&&snr==null)
            raw
        }
        else -> error("UNKNOWN_MODEL")
    }
}
fun main(args:Array<String>){
    require(args.size==1)
    val raw=File(args[0]).readBytes()
    require(sha(raw)=="ff900e12c3d55a90340697ab8a7593a7c387bb4ff7202d3fbe95f1c4cad764e0")
    val lines=raw.toString(Charsets.UTF_8).trimEnd().lines()
    require(lines.first()=="kind\traw\tW\tdepth\terror\tsnr\texpected"&&lines.size==141)
    val count=linkedMapOf<String,Int>();var maxRel=0.0
    for(line in lines.drop(1)){
        val v=line.split('\t');require(v.size==7)
        fun optional(i:Int):Double?=if(v[i]=="NA")null else v[i].toDouble()
        val q=gain(v[0],v[1].toDouble(),v[2].toDouble(),optional(3),optional(4),optional(5))
        val expected=v[6].toDouble();require(near(q,expected))
        maxRel=max(maxRel,abs(q-expected)/max(abs(expected),1e-300))
        count[v[0]]=1+(count[v[0]]?:0)
    }
    require(count==mapOf("NATIVE_TWO_LEVEL" to 48,"KOTLIN_TWO_LEVEL" to 90,"COHERENT_SEPARATE_BASELINES" to 2))
    var rejections=0
    for(bad in listOf(
        listOf("UNKNOWN","1","1","NA","NA","NA"),
        listOf("KOTLIN_TWO_LEVEL","NaN","1","NA","NA","NA"),
        listOf("KOTLIN_TWO_LEVEL","1","0","NA","NA","NA"),
        listOf("NATIVE_TWO_LEVEL","1","1","1","1","1"),
        listOf("NATIVE_TWO_LEVEL","1","2","1","1","2"),
        listOf("COHERENT_SEPARATE_BASELINES","1","1","1","NA","NA")
    )){
        try {
            fun optional(i:Int):Double?=if(bad[i]=="NA")null else bad[i].toDouble()
            gain(bad[0],bad[1].toDouble(),bad[2].toDouble(),optional(3),optional(4),optional(5))
            error("INVALID_INPUT_ACCEPTED")
        } catch(e:IllegalArgumentException){rejections++}
        catch(e:IllegalStateException){if(e.message=="INVALID_INPUT_ACCEPTED")throw e;rejections++}
    }
    require(rejections==6)
    println("CONDITIONAL_WHITE_GAIN_PARITY_140/140 $count MAX_RELATIVE_ERROR=$maxRel FAIL_CLOSED=$rejections FAP_UNAVAILABLE")
}

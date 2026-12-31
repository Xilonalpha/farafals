package syntesys.research.terminal
import java.io.DataInputStream
import java.io.File
import kotlin.math.*

private const val MAX=60
private const val STEP=120.0/86400.0
private val orders=intArrayOf(0,1,5,15,30,60)
data class Curve(val t:DoubleArray,val y:DoubleArray,val run:IntArray)
private fun curve(file:File):Curve {
 val input=DataInputStream(file.inputStream().buffered());val n=input.readInt();check(n>2*MAX)
 val t=DoubleArray(n);val y=DoubleArray(n);val run=IntArray(n)
 repeat(n){i->t[i]=input.readDouble();y[i]=input.readDouble();val e=input.readDouble();check(t[i].isFinite()&&y[i].isFinite()&&e.isFinite()&&e>0)
 if(i>0){val dt=t[i]-t[i-1];check(dt>0);run[i]=if(dt>=.5*STEP && dt<=1.5*STEP)run[i-1]+1 else 0}}
 check(input.read()==-1);input.close();return Curve(t,y,run)
}
data class Model(val p:Int,val a:DoubleArray,val center:Double,val sigma:Double)
private fun fit(c:Curve,end:Int,p:Int):Model {
 check(end>2*MAX)
 val mu=(0 until end).sumOf{c.y[it]}/end
 val cov=DoubleArray(p+1){k->(k until end).sumOf{i->if(c.run[i]>=k)(c.y[i]-mu)*(c.y[i-k]-mu)else 0.0}/end}
 check(cov[0]>0 && cov.all{it.isFinite()})
 var a=DoubleArray(0);var e=cov[0]
 for(k in 1..p){
  val rk=(cov[k]-(1 until k).sumOf{j->a[j-1]*cov[k-j]})/e
  check(rk.isFinite()&&abs(rk)<1)
  val next=DoubleArray(k);for(j in 1 until k)next[j-1]=a[j-1]-rk*a[k-j-1];next[k-1]=rk;a=next;e*=1-rk*rk;check(e.isFinite()&&e>0)
 }
 val model=Model(p,a,mu,sqrt(e))
 // Stable innovation second moment on the same contiguous-row mask.
 val idx=(MAX until end).filter{c.run[it]>=MAX};check(idx.isNotEmpty())
 val residual=idx.map{innov(c,it,model)}
 val sigma=sqrt(residual.sumOf{it*it}/residual.size);check(sigma.isFinite()&&sigma>0)
 return Model(p,a,mu,sigma)
}
private fun innov(c:Curve,i:Int,m:Model):Double{
 var z=c.y[i]-m.center
 for(j in 1..m.p) z-=m.a[j-1]*(c.y[i-j]-m.center)
 return z
}
private fun valid(c:Curve,lo:Int=MAX)= (max(MAX,lo) until c.t.size).filter{c.run[it]>=MAX}
private fun stats(c:Curve,m:Model):List<Double>{
 val idx=valid(c);check(idx.size>MAX);val u=DoubleArray(c.t.size){Double.NaN};for(i in idx)u[i]=innov(c,i,m)
 val mu=idx.sumOf{u[it]}/idx.size;val v=idx.sumOf{(u[it]-mu).pow(2)}/idx.size;check(v>0)
 val out=mutableListOf(idx.size.toDouble(),mu,sqrt(v),sqrt(v)/m.sigma,idx.sumOf{((u[it]-mu)/sqrt(v)).pow(4)}/idx.size)
 for(lag in listOf(1,5,15,30,60)){
  val j=idx.filter{it>=lag && c.run[it]>=MAX+lag && u[it-lag].isFinite()};check(j.isNotEmpty())
  val cross=j.sumOf{(u[it]-mu)*(u[it-lag]-mu)}
  val a=j.sumOf{(u[it]-mu).pow(2)};val b=j.sumOf{(u[it-lag]-mu).pow(2)}
  out.add(cross/sqrt(a*b))
 }
 return out
}
private fun box(t:Double,epoch:Double,period:Double,hours:Double):Double{
 val center=epoch+floor((t-epoch)/period+.5)*period;val half=hours/48
 return (max(0.0,min(t+STEP/2,center+half)-max(t-STEP/2,center-half))/STEP).coerceIn(0.0,1.0)
}
private fun score(c:Curve,m:Model,epoch:Double,p:Double,h:Double):List<Double>{
 val x=DoubleArray(c.t.size){box(c.t[it],epoch,p,h)}
 val idx=valid(c);val xf=DoubleArray(idx.size);val yf=DoubleArray(idx.size)
 for(k in idx.indices){
  val i=idx[k];var xx=x[i];for(j in 1..m.p)xx-=m.a[j-1]*x[i-j];xf[k]=xx;yf[k]=innov(c,i,m)
 }
 // AR-filtered constant is 1-sum(a), constant on full-history rows.
 val xm=xf.average();val ym=yf.average();val xx=xf.sumOf{(it-xm).pow(2)};check(xx>0&&xx.isFinite())
 val dot=xf.indices.sumOf{(xf[it]-xm)*(yf[it]-ym)};val dep=-dot/xx;val se=m.sigma/sqrt(xx)
 return listOf(idx.size.toDouble(),dep*1e6,se*1e6,dep/se,xx)
}
fun main(args:Array<String>){
 val paired=File(args[0]); val original=File(args[1]);val out=File(args[2]);check(out.mkdirs()||out.isDirectory)
 val records=File(args[3]).readLines().map{it.split('\t')};check(records.size==13)
 val mode=args[4]
 if(mode=="A"){
  for(r in records){
   val ord=r[0];val c=curve(File(original,"$ord-000.input.bin"));val split=c.t.indexOfFirst{it>=(c.t.first()+c.t.last())/2};check(split>2*MAX)
   val ids=valid(c,split);check(ids.size>MAX)
   val fits=orders.map{p->val m=fit(c,split,p);p to ids.sumOf{innov(c,it,m).pow(2)}/ids.size}
   val selected=fits.minWith(compareBy<Pair<Int,Double>>{it.second}.thenBy{it.first}).first
   val ms=listOf("AR0" to fit(c,c.t.size,0),"AR1" to fit(c,c.t.size,1),"SELECTED" to fit(c,c.t.size,selected))
   for((label,m)in ms)println(listOf(ord,label,m.p,m.center,m.sigma,m.a.joinToString(","),fits.joinToString(","){it.first.toString()+":"+it.second},ids.size).joinToString("\t"))
  }
 }else if(mode=="ROBUST" || mode=="ROBUST_TYPED"){
  robustReplay(paired,out,records,mode=="ROBUST_TYPED")
 }else if(mode=="NULL"){
  nullReplay(paired,original,out,records)
 }else{
  check(mode=="B");val mods=File(out,"A-MODELS.tsv").readLines().map{it.split('\t')}.groupBy{it[0]}
  for(r in records){
   val ord=r[0];val epoch=r[1].toDouble()
   val ms=mods.getValue(ord).map{v->v[1] to Model(v[2].toInt(),if(v[5].isEmpty())doubleArrayOf()else v[5].split(',').map{it.toDouble()}.toDoubleArray(),v[3].toDouble(),v[4].toDouble())}
   for(d in listOf(0,50,80,120,300,800)){
    val c=curve(File(paired,"$ord-${d.toString().padStart(3,'0')}.B.bin"))
    for((label,m)in ms){
     if(d==0)println((listOf("NOISE",ord,label,m.p)+stats(c,m)).joinToString("\t"))
     for(ph in listOf(0,25,50,75))println((listOf("SCORE",ord,d,label,m.p,ph)+score(c,m,epoch+2*ph/100.0,2.0,1.0)).joinToString("\t"))
    }
   }
  }
 }
}

private data class SparseTemplate(val tag:String,val phase:Int,val ii:IntArray,val vv:DoubleArray,val mean:Double,val norm:Double)
private fun template(c:Curve,m:Model,idx:List<Int>,tag:String,phase:Int,epoch:Double,p:Double,h:Double):SparseTemplate{
 val x=DoubleArray(c.t.size){box(c.t[it],epoch,p,h)}
 val ii=ArrayList<Int>();val vv=ArrayList<Double>()
 for(k in idx.indices){
  val i=idx[k];var xx=x[i];for(j in 1..m.p)xx-=m.a[j-1]*x[i-j]
  if(xx!=0.0){ii.add(k);vv.add(xx)}
 }
 val mean=vv.sum()/idx.size;val norm=sqrt(vv.sumOf{(it-mean).pow(2)}+(idx.size-vv.size)*mean*mean);check(norm>0&&norm.isFinite())
 return SparseTemplate(tag,phase,ii.toIntArray(),vv.toDoubleArray(),mean,norm)
}
private fun standardized(template:SparseTemplate,u:DoubleArray,total:Double,sigma:Double):Double{
 var dot=0.0
 for(k in template.ii.indices)dot+=template.vv[k]*u[template.ii[k]]
 return -(dot-template.mean*total)/(sigma*template.norm)
}
private fun nullReplay(paired:File,original:File,out:File,records:List<List<String>>){
 val mods=File(out,"A-MODELS.tsv").readLines().map{it.split('\t')}.filter{it[1]=="SELECTED"}.associateBy{it[0]}
 check(mods.size==13)
 val reps=1024
 for(r in records){
  val ord=r[0];val v=mods.getValue(ord);val m=Model(v[2].toInt(),if(v[5].isEmpty())doubleArrayOf()else v[5].split(',').map{it.toDouble()}.toDoubleArray(),v[3].toDouble(),v[4].toDouble())
  val a=curve(File(original,"$ord-000.input.bin"));val b=curve(File(paired,"$ord-000.B.bin"));val ai=valid(a);val bi=valid(b)
  val raws=DoubleArray(ai.size){innov(a,ai[it],m)};val mean=raws.average();val pool=DoubleArray(raws.size){raws[it]-mean}
  check(pool.all{it.isFinite()});val sigma=m.sigma
  val ns=File(paired.parentFile,"output/$ord-000.nomination.tsv").readLines().map{it.split('\t')};check(ns.size==8&&ns.map{it[0]}.toSet().size==8)
  val t=ns.flatMap{n->check(n[1]=="MEASURED");listOf(0,25,50,75).map{ph->template(b,m,bi,n[0],ph,n[3].toDouble()+n[2].toDouble()*ph/100.0,n[2].toDouble(),n[4].toDouble())}}
  check(t.size==32)
  val actual=DoubleArray(bi.size){innov(b,bi[it],m)};val total=actual.sum();val values=t.map{standardized(it,actual,total,sigma)}
  for(i in t.indices)println(listOf("REAL",ord,t[i].tag,t[i].phase,values[i],t[i].norm,t[i].ii.size).joinToString("\t"))
  val random=java.util.Random(2026123100L+ord.toInt());val x=DoubleArray(bi.size)
  repeat(reps){rep->
   var sum=0.0;for(i in x.indices){x[i]=pool[random.nextInt(pool.size)];sum+=x[i]}
   var maxPrimary=Double.NEGATIVE_INFINITY;var maxAll=Double.NEGATIVE_INFINITY
   for(q in t){val z=standardized(q,x,sum,sigma);maxAll=max(maxAll,z);if(q.phase==0)maxPrimary=max(maxPrimary,z)}
   check(maxPrimary.isFinite()&&maxAll.isFinite())
   println(listOf("SIM",ord,rep,maxPrimary,maxAll).joinToString("\t"))
  }
 }
}

private fun gain(n:Double,i:Double,sigma:Double):Double{
 check(n.isFinite()&&i.isFinite()&&i>0&&sigma>0)
 return .5*(max(0.0,n)/sqrt(i)/sigma).pow(2)
}
private data class Robust(val full:Double,val lower:Double,val events:Int,val controls:DoubleArray,val contrast:Double)
private class Unmeasured(val reason:String,val n:Int):RuntimeException(reason)
private fun robust(c:Curve,m:Model,epoch:Double,p:Double,h:Double):Robust{
 val idx=(m.p until c.t.size).filter{c.run[it]>=m.p}; val nrows=idx.size;val x=DoubleArray(c.t.size){box(c.t[it],epoch,p,h)};val cycle=LongArray(c.t.size){floor((c.t[it]-epoch)/p+.5).toLong()}
 val y=DoubleArray(nrows){innov(c,idx[it],m)};val ym=y.average();val yc=DoubleArray(nrows){y[it]-ym};val event=linkedMapOf<Long,DoubleArray>()
 val xf=DoubleArray(nrows)
 for(k in idx.indices){
  val i=idx[k]
  if(x[i]!=0.0){event.getOrPut(cycle[i]){DoubleArray(nrows)}[k]+=x[i];xf[k]+=x[i]}
  for(j in 1..m.p){val xx=-m.a[j-1]*x[i-j];if(xx!=0.0){event.getOrPut(cycle[i-j]){DoubleArray(nrows)}[k]+=xx;xf[k]+=xx}}
 }
 val events=event.values.filter{z->z.any{it!=0.0}};if(events.size<3)throw Unmeasured("FEWER_THAN_3_FILTERED_EVENTS",events.size)
 val xm=xf.average();val xc=DoubleArray(nrows){xf[it]-xm};val info=xc.sumOf{it*it};if(info<=0)throw Unmeasured("NONPOSITIVE_MAIN_INFO",events.size)
 val N=-xc.indices.sumOf{xc[it]*yc[it]};val full=gain(N,info,m.sigma)
 var lower=full
 for(z in events){
  val zm=z.average();var zi=0.0;var cross=0.0;var zn=0.0
  for(i in z.indices){val w=z[i]-zm;zi+=w*w;cross+=w*xc[i];zn-=w*yc[i]}
  val removed=info+zi-2*cross;if(removed<=0.0)throw Unmeasured("NONPOSITIVE_OMISSION_INFO",events.size)
  lower=min(lower,gain(N-zn,removed,m.sigma))
 }
 val controls=DoubleArray(3){j->
  val pp=epoch+p*(j+1)/4
  val x1=DoubleArray(c.t.size){box(c.t[it],pp,p,h)}
  val f=DoubleArray(nrows){k->val i=idx[k];var xx=x1[i];for(l in 1..m.p)xx-=m.a[l-1]*x1[i-l];xx}
  val mm=f.average();val ii=f.sumOf{(it-mm).pow(2)};if(ii<=0.0)throw Unmeasured("NONPOSITIVE_CONTROL_INFO_PHASE_"+(25*(j+1)),events.size)
  val nn=-f.indices.sumOf{(f[it]-mm)*yc[it]};gain(nn,ii,m.sigma)
 }
 return Robust(full,lower,events.size,controls,lower-controls.max())
}
private fun robustReplay(paired:File,out:File,records:List<List<String>>,typed:Boolean){
 val mods=File(out,"A-MODELS.tsv").readLines().map{it.split('\t')}.filter{it[1]=="SELECTED"}.associateBy{it[0]}
 for(r in records){
  val ord=r[0];val v=mods.getValue(ord);val m=Model(v[2].toInt(),if(v[5].isEmpty())doubleArrayOf()else v[5].split(',').map{it.toDouble()}.toDoubleArray(),v[3].toDouble(),v[4].toDouble())
  for(d in listOf(0,50,80,120,300,800)){
   val stem="$ord-${d.toString().padStart(3,'0')}"
   val b=curve(File(paired,"$stem.B.bin"))
   val ns=File(paired.parentFile,"output/$stem.nomination.tsv").readLines().map{it.split('\t')};check(ns.size==8)
   for(n in ns){check(n[1]=="MEASURED");val x=try {robust(b,m,n[3].toDouble(),n[2].toDouble(),n[4].toDouble())} catch(e:Unmeasured){
     val row=listOf(stem,n[0],"UNAVAILABLE")+if(typed)listOf(e.reason,e.n)else emptyList()
     println(row.joinToString("\t"));continue
    }
    check(x.full.isFinite()&&x.lower.isFinite()&&x.controls.all{it.isFinite()}&&x.contrast.isFinite()&&x.lower<=x.full)
    println((listOf(stem,n[0],"MEASURED",x.events,x.full,x.lower)+x.controls.toList()+x.contrast).joinToString("\t"))
   }
  }
 }
}

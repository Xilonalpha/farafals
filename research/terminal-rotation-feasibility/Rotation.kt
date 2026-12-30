import java.io.*
import kotlin.math.*
/** Research diagnostic only. Use archived A covariance; no B optimization. */
fun main(args:Array<String>){
 DataInputStream(BufferedInputStream(FileInputStream(args[0]))).use{ f ->
 DataOutputStream(BufferedOutputStream(FileOutputStream(args[1]))).use{ o ->
 val cases=f.readInt();o.writeInt(cases)
 repeat(cases){
  val id=f.readInt();val n=f.readInt();val amp=f.readDouble();val tau=f.readDouble();val jitter=f.readDouble()
  val t=DoubleArray(n);val y=DoubleArray(n);val err=DoubleArray(n)
  repeat(n){i->t[i]=f.readDouble();y[i]=f.readDouble();err[i]=f.readDouble()}
  val a=Array(3){DoubleArray(n)};val st=DoubleArray(3);var state=0.0
  repeat(n){i->
   val d=err[i]*err[i]+jitter*jitter+amp*amp-amp*amp*state;check(d>0)
   val w=(amp-amp*state)/d
   val src=doubleArrayOf(1.0,(t[i]-t[0])/(t[n-1]-t[0]),y[i]-y[0])
   val phi=if(i<n-1)exp(-(t[i+1]-t[i])/tau) else 0.0
   repeat(3){j->val v=src[j]-amp*st[j];a[j][i]=v/sqrt(d);st[j]=phi*(st[j]+w*v)}
   state=phi*phi*(state+d*w*w)
  }
  // Two LAPACK-sign-compatible Householder steps; residual coordinates are Q^T y after rank 2.
  for(k in 0..1){
   val x=a[k];var norm=0.0;for(i in k until n)norm=hypot(norm,x[i]);check(norm>0)
   val beta=if(x[k]>=0)-norm else norm
   val v=DoubleArray(n-k);v[0]=1.0;for(i in k+1 until n)v[i-k]=x[i]/(x[k]-beta)
   val coeff=(beta-x[k])/beta
   for(j in k+1..2){var dot=0.0;for(i in k until n)dot+=v[i-k]*a[j][i];for(i in k until n)a[j][i]-=coeff*v[i-k]*dot}
  }
  o.writeInt(id);o.writeInt(n-2);for(i in 2 until n)o.writeDouble(a[2][i])
 }
 check(f.read()==-1)
 }}}

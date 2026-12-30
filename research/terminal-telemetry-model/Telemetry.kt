import java.io.*
import kotlin.math.*
/** Research-only independent variable-rank whitening and Householder check.
 * Covariance parameters are sealed in A before independent B evaluation.
 */
fun main(args:Array<String>){
 DataInputStream(BufferedInputStream(FileInputStream(args[0]))).use{ f ->
 DataOutputStream(BufferedOutputStream(FileOutputStream(args[1]))).use{ o ->
 val cases=f.readInt();o.writeInt(cases);check(cases==12)
 repeat(cases){
  val id=f.readInt();val n=f.readInt();val m=f.readInt();check(m==3||m==6)
  val amp=f.readDouble();val tau=f.readDouble();val jitter=f.readDouble()
  val t=DoubleArray(n);val e=DoubleArray(n);val a=Array(m){DoubleArray(n)}
  repeat(n){i->t[i]=f.readDouble();e[i]=f.readDouble();repeat(m){j->a[j][i]=f.readDouble()}}
  val s=DoubleArray(m);var state=0.0;var logdet=0.0
  repeat(n){i->
   val d=e[i]*e[i]+jitter*jitter+amp*amp-amp*amp*state;check(d>0)
   val w=(amp-amp*state)/d
   val phi=if(i<n-1)exp(-(t[i+1]-t[i])/tau) else 0.0
   repeat(m){j->val v=a[j][i]-amp*s[j];a[j][i]=v/sqrt(d);s[j]=phi*(s[j]+w*v)}
   state=phi*phi*(state+d*w*w);logdet+=ln(d)
  }
  for(k in 0 until m-1){
   val x=a[k];var norm=0.0;for(i in k until n)norm=hypot(norm,x[i]);check(norm>0)
   val beta=if(x[k]>=0)-norm else norm
   val v=DoubleArray(n-k);v[0]=1.0;for(i in k+1 until n)v[i-k]=x[i]/(x[k]-beta)
   val coeff=(beta-x[k])/beta
   for(j in k+1 until m){var dot=0.0;for(i in k until n)dot+=v[i-k]*a[j][i];for(i in k until n)a[j][i]-=coeff*v[i-k]*dot}
  }
  var sq=0.0;for(i in m-1 until n)sq+=a[m-1][i]*a[m-1][i]
  o.writeInt(id);o.writeInt(n-m+1);o.writeDouble(-.5*(sq+logdet+n*ln(2*PI)))
  for(i in m-1 until n)o.writeDouble(a[m-1][i])
 }
 check(f.read()==-1)
 }}}

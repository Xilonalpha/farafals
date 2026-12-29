package com.synthesis.engine.xilon
import java.io.DataInputStream
import java.io.File
import java.security.MessageDigest
private fun sha(f:File)=MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it)}
private fun mul(A:Array<DoubleArray>,z:DoubleArray):DoubleArray=DoubleArray(z.size){i->var x=0.0;for(j in z.indices)x+=A[i][j]*z[j];x}
private fun accumulate(a:DoubleArray,b:DoubleArray,u:Double,c:IntArray){
 var top=0
 for(i in 1 until a.size)if(a[i]>a[top])top=i
 if(b.any{it>u})c[0]++
 if(b[top]>u)c[1]++
 if(a.indices.any{a[it]>u&&b[it]>u})c[2]++
 if(a[top]>u&&b[top]>u)c[3]++
}
fun main(args:Array<String>){
 val f=File(args[0]);require(sha(f)=="18ab85a020c7705b5f97a434a519d8298fb9a5a7a7cba99524f50109d06c32e4")
 DataInputStream(f.inputStream().buffered()).use { d->
  val magic=ByteArray(4);d.readFully(magic);require(String(magic)=="GMC1"&&d.readInt()==9)
  val u=d.readDouble();val m=d.readInt();require(m==1024)
  repeat(9){val id=d.readInt();val n=d.readInt();require(n in 1..98)
   val A=Array(n){DoubleArray(n){d.readDouble()}};val B=Array(n){DoubleArray(n){d.readDouble()}}
   val z=Array(m){DoubleArray(n){d.readDouble()}};val w=Array(m){DoubleArray(n){d.readDouble()}}
   val ind=IntArray(4);val shared=IntArray(4)
   for(i in 0 until m){val a=mul(A,z[i]);accumulate(a,mul(B,w[i]),u,ind);accumulate(a,mul(B,z[i]),u,shared)}
   println(listOf(id,ind.joinToString(","),shared.joinToString(",")).joinToString("\t"))
  }
  require(d.read()==-1)
 }
}

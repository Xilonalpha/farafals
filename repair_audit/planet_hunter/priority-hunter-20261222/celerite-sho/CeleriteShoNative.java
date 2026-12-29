package com.synthesis.engine.xilon;
public final class CeleriteShoNative {
   static {System.loadLibrary("celerite_sho");}
   private native double[] nativeWhiten(double[] time,double[] variance,double[] rhs,int cols,double s0,double w0,double q);
   public static void main(String[] args) {
     CeleriteShoNative bridge = new CeleriteShoNative();
     final int n=200,cols=3;
     double[] t=new double[n],v=new double[n],y=new double[n*cols];
     for(int i=0;i<n;++i){
       t[i]=i*.01+.0001*(i%3);
       v[i]=.0004*(1+.1*(i%7));
       y[i*cols]=1;
       y[i*cols+1]=Math.sin(i*.17);
       y[i*cols+2]=i%11==0?-1:0;
     }
     double[] z=bridge.nativeWhiten(t,v,y,cols,.03,2,1.3);
     if(z==null||z.length!=1+n*cols)throw new AssertionError("JNI output size");
     if(bridge.nativeWhiten(t,v,y,cols+1,.03,2,1.3)!=null)throw new AssertionError("bad dimension accepted");
     if(bridge.nativeWhiten(t,v,y,cols,.03,2,-1)!=null)throw new AssertionError("bad Q accepted");
     for(double value:z){if(!Double.isFinite(value))throw new AssertionError("nonfinite");System.out.println(value);}
   }
}

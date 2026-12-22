package com.synthesis.engine.xilon;

import java.util.Arrays;

/**
 * Time-windowed Wotan 2.0 biweight location, derived from upstream
 * slider.py/location_estimates.py at 207f4b6ba9224daffeebd4653fc69816836da84f.
 * Copyright (c) 2019 Michael Hippke; MIT, see WOTAN_LICENSE.txt.
 * No mask, no edge cutoff. Nonfinite input is rejected rather than inferred.
 */
public final class WotanBiweight {
    private WotanBiweight() {}
    private static double medianSorted(double[] x) {
        return x.length%2==1 ? x[x.length/2] : (x[x.length/2-1]+x[x.length/2])/2;
    }
    private static double step(double[] sorted, double center, double cmad) {
        double dw=0,w=0;
        for(double value:sorted){
            double d=value-center, u=d*cmad;
            if(Math.abs(u)>=1) continue;
            double f=1-u*u; double v=f*f;
            dw+=d*v; w+=v;
        }
        return w==0 ? Double.NaN : center+dw/w;
    }
    public static double location(double[] sorted) {
        double center=medianSorted(sorted);
        double[] abs=new double[sorted.length];
        for(int j=0;j<sorted.length;j++) abs[j]=Math.abs(sorted[j]-center);
        Arrays.sort(abs);
        double mad=medianSorted(abs);
        if(mad==0) return center;
        double cmad=1/(5*mad), tol=1e-6*mad;
        int n=0;
        while(n<1000) {
            double c1=step(sorted,center,cmad); n++;
            if(!Double.isFinite(c1) || Math.abs(c1-center)<=tol || n>=1000) return c1;
            double c2=step(sorted,c1,cmad); n++;
            if(!Double.isFinite(c2) || Math.abs(c2-c1)<=tol) return c2;
            double step1=c1-center, step2=c2-c1; center=c2;
            if(step1!=0) {double rate=step2/step1; if(rate>0 && rate<0.9) center=c2+step2*rate/(1-rate);}
        }
        return center;
    }
    /** Each segment is separated by a strictly greater than gapDays gap; centered
     * lower inclusive and upper exclusive window, exactly as upstream. */
    public static double[] trend(double[] times,double[] flux,double windowDays,double gapDays,Runnable check) {
        if(times.length!=flux.length || times.length==0 ||
                !Double.isFinite(windowDays)||windowDays<=0||!Double.isFinite(gapDays)||gapDays<=0)
            throw new IllegalArgumentException("Invalid Wotan input");
        for(int i=0;i<times.length;i++) if(!Double.isFinite(times[i])||!Double.isFinite(flux[i]) ||
                (i>0 && times[i]<=times[i-1])) throw new IllegalArgumentException("Unsorted/nonfinite Wotan input");
        double[] result=new double[times.length];
        for(int start=0;start<times.length;) {
            int end=start+1;
            while(end<times.length && times[end]-times[end-1]<=gapDays) end++;
            int lo=start,hi=start;
            for(int i=start;i<end;i++) {
                if((i&127)==0) check.run();
                while(lo<end && times[lo]<times[i]-windowDays/2)lo++;
                while(hi<end && times[hi]<times[i]+windowDays/2)hi++;
                if(hi<=lo) {result[i]=Double.NaN; continue;}
                double[] sorted=Arrays.copyOfRange(flux,lo,hi); Arrays.sort(sorted);
                result[i]=location(sorted);
            }
            start=end;
        }
        return result;
    }
}

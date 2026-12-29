// Standalone research JNI only. No linkage to the Android library.
// The (period/256)/10 phase step gives exactly 2560 intended bins.
// Prefix sums extend through the complete longest box for every start.
#include <jni.h>
#include <math.h>
#include <float.h>
#include <stdint.h>
#include <stdlib.h>
enum { N=2560, WIDTH=250, LENGTH=N+WIDTH };
JNIEXPORT jdoubleArray JNICALL
Java_com_synthesis_engine_xilon_Circular_match(JNIEnv *env,jobject self,
        jdoubleArray data,jdouble p) {
    (void)self;
    if(!data || !isfinite(p) || p/256<DBL_EPSILON) return NULL;
    jsize size=(*env)->GetArrayLength(env,data);
    if(size<6 || size%3) return NULL;
    int n=size/3;
    double *v=(*env)->GetDoubleArrayElements(env,data,NULL);
    if(!v) return NULL;
    double *w=calloc(2*LENGTH,sizeof(double));
    double *f=w?w+LENGTH:NULL;
    double total=0,light=0,d=(p/256)/10;
    double best[7]={-INFINITY};
    int valid=w!=NULL && v[0]==0;
    for(int k=0;k<n && valid;k++){
        double t=v[k], y=v[k+n], varinv=v[k+2*n];
        valid=isfinite(t) && t>=0 && t/p<0x1p40 && isfinite(y) && isfinite(varinv) && varinv>0;
        if(!valid) break;
        double cell=(t-p*floor(t/p))/d;
        if(!isfinite(cell) || cell<0 || cell>=N){valid=0;break;}
        int ix=(int)cell+1;
        double m=y*varinv;
        w[ix]+=varinv; f[ix]+=m;
        total+=varinv; light+=m;
    }
    (*env)->ReleaseDoubleArrayElements(env,data,v,JNI_ABORT);
    if(!valid || !isfinite(total) || !isfinite(light)){free(w);return NULL;}
    for(int i=1;i<WIDTH;i++){w[N+i]=w[i]; f[N+i]=f[i];}
    for(int i=1;i<LENGTH;i++){
        w[i]+=w[i-1]; f[i]+=f[i-1];
        if(!isfinite(w[i]) || !isfinite(f[i])){free(w);return NULL;}
    }
    for(int width=10;width<=WIDTH;width+=10){
        for(int start=0;start<N;start++){
            int end=start+width;
            double m=w[end]-w[start], other=total-m;
            if(m<DBL_EPSILON || other<DBL_EPSILON) continue;
            double inner=f[end]-f[start];
            double depth=(light-inner)/other-inner/m;
            double score=.5*m*depth*depth;
            if(!isfinite(score)){free(w);return NULL;}
            if(depth<0 || score<=best[0]) continue;
            best[0]=best[6]=score;
            best[1]=depth;
            best[2]=sqrt(1/m+1/other);
            best[3]=width*d;
            best[4]=fmod(start*d+best[3]/2,p);
            best[5]=depth/best[2];
        }
    }
    free(w);
    for(int j=0;j<7;j++) if(!isfinite(best[j])) return NULL;
    jdoubleArray result=(*env)->NewDoubleArray(env,7);
    if(result) (*env)->SetDoubleArrayRegion(env,result,0,7,best);
    return result;
}

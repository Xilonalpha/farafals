// Astropy v8.0.3 bls.c is included unmodified. See assets/licenses/Astropy-LICENSE.rst.
#include <jni.h>
#include "bls.c"

JNIEXPORT jdoubleArray JNICALL
Java_com_synthesis_engine_xilon_AstropyBls_power(JNIEnv *env, jobject self,
        jdoubleArray data, jdouble period) {
    if (!data || !isfinite(period) || period/256.0 < DBL_EPSILON) return NULL;
    jsize size = (*env)->GetArrayLength(env,data);
    if (size < 6 || size%3) return NULL;
    int n = size/3;
    double *v = (*env)->GetDoubleArrayElements(env,data,NULL);
    if (!v) return NULL;
    double durations[25], result[7] = {0};
    for (int i=0; i<25; i++) durations[i] = period*(i+1)/256.0;
    int ok = 1;
    for (int i=0; i<n; i++) {
        // Bound phase-index arithmetic before passing data to upstream C.
        if (!isfinite(v[i]) || v[i]<0 || v[i]/period>=0x1p40 ||
            !isfinite(v[i+n]) || !isfinite(v[i+2*n]) || v[i+2*n]<=0) {
            ok=0;
            break;
        }
    }
    if (ok) ok = !run_bls(n,v,v+n,v+2*n,1,&period,25,durations,10,1,
            result,result+1,result+2,result+3,result+4,result+5,result+6);
    (*env)->ReleaseDoubleArrayElements(env,data,v,JNI_ABORT);
    if (!ok) return NULL;
    for (int i=0;i<7;i++) if (!isfinite(result[i])) return NULL;
    jdoubleArray out = (*env)->NewDoubleArray(env,7);
    if (out) (*env)->SetDoubleArrayRegion(env,out,0,7,result);
    return out;
}

"""Generate a host-only instrumented copy from exact unchanged vendor sources."""
import hashlib
import pathlib
import sys
P=pathlib.Path
root=P.cwd()
out=P(sys.argv[1]).resolve(strict=True)
base=root/"app/src/main/cpp/astropy"
def pinned(name,digest):
    p=base/name
    b=p.read_bytes()
    if hashlib.sha256(b).hexdigest()!=digest:raise ValueError("VENDOR_PIN")
    return b.decode("utf-8")
def once(s,old,new):
    if s.count(old)!=1:raise ValueError("VENDOR_ANCHOR")
    return s.replace(old,new,1)
c=pinned("bls.c","c278224544ab517de9089183779de5dec7e6e3137ad7d68ac1744be1cb3fda56")
c=once(c,"void compute_objective(","static void status_compute_objective(")
if c.count("compute_objective(")!=3:raise ValueError("OBJECTIVE_ANCHORS")
c=c.replace("        compute_objective(","        status_compute_objective(")
# The definition name above is untouched; both calls must now match.
if c.count("status_compute_objective(")!=3:raise ValueError("OBJECTIVE_RENAME")
c=once(c,"int run_bls(","static int run_bls_with_status(")
c=once(c,"double *best_log_like   // The log likelihood at maximum\n)","double *best_log_like,  // The log likelihood at maximum\n    uint64_t *counts\n)")
c=once(c,"    // Start by finding the period and duration ranges","    // Research wrapper invokes exactly one period and one thread.\n    if (n_periods != 1) return 3;\n    // Start by finding the period and duration ranges")
# Classify skipped windows before, and unskipped windows after, the
# original objective calculation. Do not change its branch/formula.
a="""                // Skip this model if there are no points in transit
                if ((ivar_in < DBL_EPSILON) || (ivar_out < DBL_EPSILON)) {
                    continue;
                }"""
b="""                // Scope: exact loop opportunities, including vendor skips.
                ++counts[0];
                // Skip this model if there are no points in transit
                if ((ivar_in < DBL_EPSILON) || (ivar_out < DBL_EPSILON)) {
                    if (isfinite(ivar_in) && isfinite(ivar_out) &&
                        ivar_in >= 0.0 && ivar_out >= 0.0 &&
                        isfinite(y_in) && isfinite(y_out)) ++counts[1];
                    else ++counts[2];
                    continue;
                }"""
c=once(c,a,b)
a="                // If this is the best result seen so far, keep it"
b="""                // Observe finite information and the vendor's exact dip
                // eligibility predicate independently of the winning update.
                if (!isfinite(ivar_in) || !isfinite(ivar_out) ||
                    !isfinite(y_in) || !isfinite(y_out) || !isfinite(objective)) {
                    ++counts[2];
                } else {
                    ++counts[3];
                    if (y_out >= y_in) {
                        ++counts[5];
                        if (objective == 0.0) ++counts[6];
                    } else ++counts[4];
                }
                // If this is the best result seen so far, keep it"""
c=once(c,a,b)
(out/"bls-status-v1.c").write_text("#include <stdint.h>\n"+c)
# Use original validation/exposure contract verbatim except explicit
# status header, typed kernel failure and raw words (possibly nonfinite).
bridge=pinned("bridge.c","bbae9bdee55e6dd09ef0fe210ad8ec0c1e6e0c05fd30e60d894f4567b224ef86")
bridge=once(bridge,'#include "bls.c"','#include "bls-status-v1.c"\n\nstatic jdoubleArray status_error(JNIEnv *env, double code) {\n    double v[15] = {0};\n    v[0] = code;\n    jdoubleArray out = (*env)->NewDoubleArray(env,15);\n    if (out) (*env)->SetDoubleArrayRegion(env,out,0,15,v);\n    return out;\n}')
bridge=once(bridge,"Java_com_synthesis_engine_xilon_AstropyBls_power(","Java_com_synthesis_engine_xilon_AstropyBls_powerStatusV1(")
bridge=once(bridge,"if (!data || !isfinite(period) || period/256.0 < DBL_EPSILON) return NULL;","if (!data || !isfinite(period) || period/256.0 < DBL_EPSILON) return status_error(env,1.0);")
bridge=once(bridge,"if (size < 6 || size%3) return NULL;","if (size < 6 || size%3) return status_error(env,1.0);")
bridge=once(bridge,"double durations[25], result[7] = {0};","double durations[25], result[7] = {0};\n    uint64_t counts[7] = {0};")
bridge=once(bridge,'''    if (ok) ok = !run_bls(n,v,v+n,v+2*n,1,&period,25,durations,10,1,
            result,result+1,result+2,result+3,result+4,result+5,result+6);
    (*env)->ReleaseDoubleArrayElements(env,data,v,JNI_ABORT);
    if (!ok) return NULL;
    for (int i=0;i<7;i++) if (!isfinite(result[i])) return NULL;
    jdoubleArray out = (*env)->NewDoubleArray(env,7);
    if (out) (*env)->SetDoubleArrayRegion(env,out,0,7,result);''','''    int kernel = ok ? run_bls_with_status(n,v,v+n,v+2*n,1,&period,25,durations,10,1,
            result,result+1,result+2,result+3,result+4,result+5,result+6,counts) : 0;
    (*env)->ReleaseDoubleArrayElements(env,data,v,JNI_ABORT);
    if (!ok) return status_error(env,1.0);
    if (kernel) return status_error(env,2.0);
    double payload[15] = {0};
    for (int i=0;i<7;i++) {
        payload[i+1] = (double)counts[i];
        payload[i+8] = result[i];
    }
    jdoubleArray out = (*env)->NewDoubleArray(env,15);
    if (out) (*env)->SetDoubleArrayRegion(env,out,0,15,payload);''')
(out/"bridge-status-v1.c").write_text(bridge)
print("EXACT_VENDOR_STATUS_COPY_GENERATED")

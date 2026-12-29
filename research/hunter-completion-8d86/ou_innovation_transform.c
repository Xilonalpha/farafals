/* Research-only scalar OU transform. Same Kalman recurrence as
 * HunterCorrelatedTransitDiagnostic, with inverse triangular simulation.
 * This is not a FAP implementation. No data are embedded. */
#include <math.h>
#include <stddef.h>
int transform(size_t n,const double *t,const double *s,const double *x,
              double amp,double tau,double jitter,int inverse,
              double *out,double *v,double *logdet) {
  if (!n || !isfinite(amp) || amp<0 || !isfinite(tau) || tau<=0 ||
      !isfinite(jitter) || jitter<0 || (inverse!=0 && inverse!=1)) return 0;
  double a2=amp*amp, j2=jitter*jitter, state=0, p=a2, ld=0;
  for(size_t i=0;i<n;++i) {
    if(!isfinite(t[i]) || !isfinite(s[i]) || s[i]<=0 || !isfinite(x[i])) return 0;
    if(i) {
      double dt=t[i]-t[i-1];
      if(!(dt>0)) return 0;
      double d=exp(-dt/tau);
      state*=d;
      p=d*d*p+a2*(-expm1(-2*dt/tau));
    }
    double meas=s[i]*s[i]+j2, total=p+meas;
    if(!isfinite(total)||total<=0) return 0;
    double root=sqrt(total), dx=inverse?root*x[i]:x[i]-state;
    out[i]=inverse?state+dx:dx/root;
    v[i]=total;
    state+=(p/total)*dx;
    p*=meas/total;
    ld+=log(total);
  }
  *logdet=ld;
  return 1;
}

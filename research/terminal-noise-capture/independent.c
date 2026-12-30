/* Semiseparable LDL factor of K_ij = amp^2 exp(-|t_i-t_j|/tau)
 * including white diagonal; profile intercept and slope by orthogonal projection. */
#include <math.h>
#include <stddef.h>
double profile(size_t n,const double *t,const double *y,const double *e,double amp,double tau,double jit) {
  double S=0,z[3]={0}; long double aa=0,ab=0,bb=0,ay=0,by=0,yy=0,logdet=0;
  for(size_t i=0;i<n;++i){
    double D=e[i]*e[i]+jit*jit+amp*amp-amp*amp*S;
    if(!(D>0))return NAN;
    double W=(amp-amp*S)/D;
    double X[3]={1.,(t[i]-t[0])/(t[n-1]-t[0]),y[i]-y[0]}, r[3];
    for(int j=0;j<3;j++){X[j]-=amp*z[j];r[j]=X[j]/sqrt(D);}
    aa+=(long double)r[0]*r[0];ab+=(long double)r[0]*r[1];bb+=(long double)r[1]*r[1];
    ay+=(long double)r[0]*r[2];by+=(long double)r[1]*r[2];yy+=(long double)r[2]*r[2];logdet+=log(D);
    if(i+1<n){double phi=exp(-(t[i+1]-t[i])/tau);S=phi*phi*(S+D*W*W);
      for(int j=0;j<3;j++)z[j]=phi*(z[j]+W*X[j]);}
  }
  long double q=bb-ab*ab/aa, v=by-ab*ay/aa;
  return (double)(-.5L*(yy-ay*ay/aa-v*v/q+logdet+n*log(2*acos(-1.))));
}

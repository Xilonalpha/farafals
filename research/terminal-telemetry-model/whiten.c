#include <math.h>
int whiten(int n,int m,const double *t,const double *err,const double *x,double amp,double tau,double ji,double *out,double *ld){
 double S=0,state[6]={0};*ld=0;
 for(int i=0;i<n;i++){
 double d=err[i]*err[i]+ji*ji+amp*amp-amp*amp*S;
 if(!(d>0)||!isfinite(d))return 1;
 double w=(amp-amp*S)/d,ph=i+1<n?exp(-(t[i+1]-t[i])/tau):0;
 for(int j=0;j<m;j++){double v=x[i*m+j]-amp*state[j];out[i*m+j]=v/sqrt(d);state[j]=ph*(state[j]+w*v);}
 S=ph*ph*(S+d*w*w);*ld+=log(d);
 } return 0;
}

/* Independent weighted box statistic from fixed-width circular prefix sums.
 * Purpose: verify the four archived Kotlin grid score streams, not a FAP. */
#include <math.h>
#include <string.h>
#include <stdint.h>
int fold(int n,const double *t,const double *y,const double *w,int bins,int np,const double *period,double *score,int32_t *count){
 if(n<10 || (bins!=256 && bins!=512)) return 1;
 double W=0,Y=0; for(int i=0;i<n;i++){ W+=w[i];Y+=w[i]*y[i]; }
 const double mu=Y/W;
 for(int j=0;j<np;j++){
  double mass[512]={0},light[512]={0},m[1025]={0},l[1025]={0};
  int rows[512]={0},c[1025]={0}; const double f=1/period[j];
  for(int i=0;i<n;i++){double cyc=t[i]*f;int b=(int)(bins*(cyc-floor(cyc)));if(b<0||b>=bins)return 2; mass[b]+=w[i];light[b]+=(y[i]-mu)*w[i];rows[b]++;}
  for(int k=0;k<2*bins;k++){int b=k%bins;m[k+1]=m[k]+mass[b];l[k+1]=l[k]+light[b];c[k+1]=c[k]+rows[b];}
  double peak=0;int ct=0;
  for(int a=0;a<bins;a++){double rw=0,ss=0;int rc=0;for(int d=1;d<=bins/256*25;d++){
   int b=a+d,k=(b-1)%bins;rw+=mass[k];ss+=light[k];rc+=rows[k];if(rc>=n-4)break;if(rows[k]==0||rc<4)continue;
   double ratio=rw/W;if(!(ratio>1e-6&&ratio<1-1e-6))continue;
   double sn=ss/W, sr=sqrt(sn*sn/(ratio*(1-ratio)));if(!isfinite(sr))return 3;ct++;
   if(ss>=0||sr<=peak)continue;
   double in=ss/rw,out=-ss/(W-rw),base=1+mu+out,depth=(out-in)/base;
   if(base>0&&isfinite(depth)&&depth>0&&depth<1)peak=sr;
  }
  }
  score[j]=peak;count[j]=ct;
 }
 return 0;
}

/* Independent signed-info replay, same original period and phase geometry.
 * No table of individual windows needed; each period is summarized. */
#include <math.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
int surface(int n,const double *t,const double *y,const double *e,int np,const double *periods,int bins,int maxw,
    double *out,int32_t *counts){
    double *w=malloc(n*sizeof(double)),*wy=malloc(n*sizeof(double));if(!w||!wy)return 1;
    double W=0,mean=0;
    for(int i=0;i<n;++i){w[i]=1/(e[i]*e[i]);W+=w[i];mean+=w[i]*y[i];}
    mean/=W;for(int i=0;i<n;++i)wy[i]=(y[i]-mean)*w[i];
    double *bw=malloc(bins*sizeof(double)),*bf=malloc(bins*sizeof(double));int *bc=malloc(bins*sizeof(int));
    if(!bw||!bf||!bc)return 2;
    for(int p=0;p<np;p++){
      memset(bw,0,bins*sizeof(double));memset(bf,0,bins*sizeof(double));memset(bc,0,bins*sizeof(int));double frequency=1/periods[p];
      for(int i=0;i<n;i++){double x=(t[i]-t[0])*frequency;int j=(int)((x-floor(x))*bins);if(j<0)j=0;else if(j>=bins)j=bins-1;bw[j]+=w[i];bf[j]+=wy[i];bc[j]++;}
      double pm=0,nm=0,best=0;int pos=0,neg=0,zero=0,bad=0;
      for(int a=0;a<bins;a++){double s=0,v=0;int c=0;
        for(int z=0;z<maxw;z++){int b=(a+z)%bins;s+=bf[b];v+=bw[b];c+=bc[b];
          if(c>=n-4)break;if(!bc[b]||c<4)continue;double frac=v/W;
          if(!(frac>1e-6&&frac<1-1e-6))continue;double sn=s/W;
          double stat=sqrt(sn*sn/(frac*(1-frac)));if(!isfinite(stat)||!isfinite(s)){bad++;continue;}
          if(s<0){pos++;if(stat>pm)pm=stat;if(stat>best){
            double inside=s/v,outside=-s/(W-v),ref=1+mean+outside,depth=(outside-inside)/ref;
            if(ref>0&&isfinite(depth)&&depth>0&&depth<1)best=stat;
          }}else if(s>0){neg++;if(stat>nm)nm=stat;}else zero++;
        }
      }
      out[p*3]=best;out[p*3+1]=pm;out[p*3+2]=nm;counts[p*4]=pos;counts[p*4+1]=neg;counts[p*4+2]=zero;counts[p*4+3]=bad;
    }
    free(w);free(wy);free(bw);free(bf);free(bc);return 0;
}

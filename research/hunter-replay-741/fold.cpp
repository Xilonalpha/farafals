// Independent numerical check restricted to the public pair.
// Build the histogram once per frequency. Evaluate all supported windows
// by prefix differences, not the incremental sums of the Kotlin implementation.
#include <cmath>
#include <algorithm>
#include <array>
extern "C" int fold(int n, const double* t, const double* y, const double* iv,
                    int bins, int trials, const double* periods,
                    double* power, int* support) {
    if ((bins!=256 && bins!=512)||n<10||trials<1) return 1;
    const int width=bins==256?25:50;
    double mass=0, flux=0;
    for(int k=0;k<n;++k) {
        if(!(iv[k]>0)||!std::isfinite(iv[k]+y[k]+t[k])||t[k]<0) return 2;
        mass+=iv[k]; flux+=iv[k]*y[k];
    }
    const double mean=flux/mass;
    if(!std::isfinite(mean)) return 3;
    #pragma omp parallel for num_threads(3) schedule(static)
    for(int j=0;j<trials;++j) {
        std::array<double, 564> w{}, z{};
        std::array<int, 564> cnt{};
        const double f=1/periods[j];
        for(int k=0;k<n;k++){
            const double cycle=t[k]*f;
            int b=1+int(bins*(cycle-std::floor(cycle)));
            cnt[b]++;
            w[b]+=iv[k];
            z[b]+=iv[k]*(y[k]-mean);
        }
        for(int i=1;i<width;i++){
            w[bins+i]=w[i]; z[bins+i]=z[i]; cnt[bins+i]=cnt[i];
        }
        for(int i=1;i<bins+width;i++){
            w[i]+=w[i-1]; z[i]+=z[i-1]; cnt[i]+=cnt[i-1];
        }
        int count=0;
        double peak2=0;
        for(int a=0;a<bins;a++) for(int b=a+1;b<=a+width;b++) {
            const int num=cnt[b]-cnt[a];
            const double m=w[b]-w[a];
            if(cnt[b]==cnt[b-1]||num<4||num>=n-4||m<=1e-6*mass||m>=0.999999*mass) continue;
            count++;
            const double d=z[a]-z[b];
            if(d<=0) continue;
            const double sr2=d*d/(m*(mass-m));
            if(sr2>peak2 && 1+mean>d/m) peak2=sr2;
        }
        power[j]=std::sqrt(peak2); support[j]=count;
    }
    return 0;
}

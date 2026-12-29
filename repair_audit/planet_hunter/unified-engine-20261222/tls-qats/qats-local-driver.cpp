/* Own reference runner; upstream qats.cpp fetched from author separately. */
#include <iostream>
#include <fstream>
#include <vector>
#include <cmath>
#include <iomanip>
#include "qats.h"
int main(int argc,char** argv){
 if(argc!=3)return 1;
 std::ifstream in(argv[1]); std::vector<double> y; double value;
 while(in>>value)y.push_back(value);
 if(y.empty() || !in.eof())return 2;
 std::ifstream mi(argv[2]); std::vector<int> valid; int bit;
 while(mi>>bit)valid.push_back(bit);
 if(valid.size()!=y.size())return 3;
 int n=y.size();
 std::cout << std::setprecision(17);
 for(int center : {720,1080,1440,2160,2880,3600,4320,5760}) {
  int a=std::floor(.95*center),b=std::ceil(1.05*center);
  for(int q : {30,60,120}) {
   double *d=new double[n-q+1];
   shConvol(y.data(),n,q,d);
   double best=0; int m=0;
   qats(d,a,b,n,q,best,m);
   int *ids=nullptr;
   std::cout<<center<<"\t"<<a<<"\t"<<b<<"\t"<<q<<"\t"<<best<<"\t"<<m;
   if(m>0){
    double test=0;
    qats_indices(d,m,a,b,n,q,test,ids);
    if(std::abs(test-best)>1e-8)return 4;
    for(int j=0;j<m;j++){
     int seen=0; if(ids[j]<0 || ids[j]+q>n)return 5;
     for(int k=ids[j];k<ids[j]+q;k++)seen+=valid[k];
     std::cout<<"\t"<<ids[j]<<":"<<seen;
    }
    delete[] ids; // original qats_indices frees d
   } else delete[] d;
   std::cout << std::endl;
  }
 }
}

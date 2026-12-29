/* SINTESYS bridge to unmodified celerite2 0.3.2 MIT src. No FAP or promotion logic.
   celerite2 copyright (c) 2020-2022 Dan Foreman-Mackey.
   Uses only Eigen MPL2-compatible headers (upstream source bundle incl licenses). */
#include <celerite2/celerite2.h>
#include <cmath>
#include <cstddef>
#include <limits>
#ifndef CELERITE_SHO_HOST
#include <jni.h>
#endif
#include <vector>

using V=Eigen::VectorXd;
using M=Eigen::Matrix<double,Eigen::Dynamic,Eigen::Dynamic,Eigen::RowMajor>;
static constexpr unsigned MAX_COLS=128;
extern "C" __attribute__((visibility("default")))
int sho_whiten(int n,int cols,const double *tt,const double *vv,const double *rhs,
               double s0,double w0,double q,double *whitened,double *logdet) noexcept {
  if(n<2 || cols<1 || cols>MAX_COLS || !tt || !vv || !rhs || !whitened || !logdet) return 1;
  if(!std::isfinite(s0)||s0<=0 || !std::isfinite(w0)||w0<=0 || !std::isfinite(q)||q<=0) return 1;
  // bounded per-batch working set; no candidate data truncation.
  if(static_cast<size_t>(n)>std::numeric_limits<size_t>::max()/sizeof(double)/(cols+16))return 1;
  try {
    Eigen::Map<const V> t_unshifted(tt,n), var(vv,n);
    Eigen::Map<const M> y(rhs,n,cols);
    if(!t_unshifted.allFinite() || !var.allFinite() || (var.array()<=0).any() || !y.allFinite())return 1;
    for(int i=1;i<n;i++) if(!(tt[i]>tt[i-1]))return 1;
    const V t=t_unshifted.array()-tt[0];
    const celerite2::SHOTerm<double> kernel(s0,w0,q);
    auto mats=kernel.get_celerite_matrices(t,var);
    const auto& c=std::get<0>(mats);
    const auto& a=std::get<1>(mats);
    const auto& U=std::get<2>(mats);
    const auto& Vmat=std::get<3>(mats);
    if(!t.allFinite() || !c.allFinite() || !a.allFinite() || (a.array()<=0).any() ||
       !U.allFinite() || !Vmat.allFinite())return 2;
    V d(n);
    typename celerite2::SHOTerm<double>::LowRank W(n,2);
    if(celerite2::core::factor(t,c,a,U,Vmat,d,W)!=0 || !d.allFinite() ||
       (d.array()<=0).any() || !W.allFinite())return 2;
    M z(n,cols);
    celerite2::core::solve_lower(t,c,U,W,y,z);
    z.array().colwise()/=d.array().sqrt();
    const double ld=d.array().log().sum();
    if(!z.allFinite() || !std::isfinite(ld))return 2;
    Eigen::Map<M>(whitened,n,cols)=z;
    *logdet=ld;
    return 0;
  } catch(...) {return 3;}
}

// One-shot covariance factor and whitened RHS. The first output is logdet;
// remainder row-major whitened matrix. Never trust a failed solve.
#ifndef CELERITE_SHO_HOST
extern "C" JNIEXPORT jdoubleArray JNICALL
Java_com_synthesis_engine_xilon_CeleriteShoNative_nativeWhiten(
    JNIEnv* env,jobject,jdoubleArray time,jdoubleArray variance,jdoubleArray rhs,
    jint cols,jdouble s0,jdouble w0,jdouble q) {
  if(!time||!variance||!rhs||cols<1||cols>MAX_COLS)return nullptr;
  const jsize n=env->GetArrayLength(time), size=env->GetArrayLength(rhs);
  if(n<2 || n!=env->GetArrayLength(variance) ||
     static_cast<jlong>(n)*cols!=size || size==std::numeric_limits<jsize>::max())return nullptr;
  try {
    std::vector<double> t(n),v(n),y(size),result(static_cast<size_t>(size)+1);
    env->GetDoubleArrayRegion(time,0,n,t.data()); if(env->ExceptionCheck())return nullptr;
    env->GetDoubleArrayRegion(variance,0,n,v.data()); if(env->ExceptionCheck())return nullptr;
    env->GetDoubleArrayRegion(rhs,0,size,y.data()); if(env->ExceptionCheck())return nullptr;
    if(sho_whiten(n,cols,t.data(),v.data(),y.data(),s0,w0,q,result.data()+1,result.data())!=0)return nullptr;
    jdoubleArray output=env->NewDoubleArray(size+1); if(!output)return nullptr;
    env->SetDoubleArrayRegion(output,0,size+1,result.data()); return output;
  } catch(...) {return nullptr;}
}

#endif

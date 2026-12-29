#include <Eigen/Dense>
#include <celerite2/celerite2.h>
#include <celerite2/terms.hpp>

#include <cmath>
#include <iostream>

int main() {
  using namespace celerite2;
  const double sigma=400., rho=.08, q=std::sqrt(.5);
  const double w0=2.*std::acos(-1.)/rho;
  const double s0=sigma*sigma/(w0*q);
  const SHOTerm<double> term(s0,w0,q);
  Eigen::VectorXd x(12), v(12), y(12);
  x << 0.,.001,.005,.0064,.021,.0226,.1,.102,.107,.301,.305,.311;
  for (int i=0;i<12;++i) {
    double e=50.+100.*i/11.;
    v[i]=e*e+100.*100.;
    y[i]=300.*std::sin(i*1.13);
  }
  auto [c,a,U,V]=term.get_celerite_matrices(x,v);
  Eigen::VectorXd d(12);
  decltype(V) W;
  if (core::factor(x,c,a,U,V,d,W)) return 1;
  Eigen::MatrixXd z(12,1), tmp(12,1);
  core::solve_lower(x,c,U,W,y,z);
  Eigen::MatrixXd K(12,12);
  const auto [ar,cr,ac,bc,cc,dc]=term.get_coefficients();
  for (int i=0;i<12;++i) for (int j=0;j<12;++j) {
    const double t=std::abs(x[i]-x[j]);
    K(i,j)=std::exp(-cc(0)*t)*(ac(0)*std::cos(dc(0)*t)+bc(0)*std::sin(dc(0)*t))+(i==j?v[i]:0.);
  }
  const Eigen::LLT<Eigen::MatrixXd> cholesky(K);
  if (cholesky.info()!=Eigen::Success) return 2;
  const Eigen::VectorXd dense_whitened=cholesky.matrixL().solve(y);
  const Eigen::VectorXd whitened=z.col(0).array()/d.array().sqrt();
  z.col(0).array()/=d.array();
  core::solve_upper(x,c,U,W,z,tmp);
  const Eigen::VectorXd dense_solution=cholesky.solve(y);
  const double whiten_error=(whitened-dense_whitened).cwiseAbs().maxCoeff();
  const double inverse_error=(tmp.col(0)-dense_solution).cwiseAbs().maxCoeff();
  std::cout << "max whitening error=" << whiten_error << " max inverse error=" << inverse_error << "\n";
  return !(whiten_error<1e-10 && inverse_error<1e-12);
}

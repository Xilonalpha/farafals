# Quadratic transit template numerical reference

The Kotlin model integrates annuli over a circular stellar disk with intensity
I(mu)=1-u1(1-mu)-u2(1-mu)^2. The flux normalizer is 1-u1/3-u2/6.
The projected separation is hypot(a sin(phi),b cos(phi)), with a/R determined
by an explicitly conditional first-to-fourth-contact duration. Parameter b
is the impact parameter. Circular orbits and a spherical star are assumptions.

The quadrature independently evaluates the standard disk occultation integral;
no batman or PyTransit source is copied or bundled. Sources inspected:
- batman 2.5.3 (GPLv3): https://github.com/lkreidberg/batman
- PyTransit 2.14.0 (metadata GPLv2, quadratic model source GPLv3-or-later;
  external reference only): https://github.com/hpparvi/PyTransit
- Mandel & Agol 2002, https://doi.org/10.1086/345520

An externally executed comparison uses 3 periods and durations, radius ratios
0.02/0.1/0.3, impacts 0/.5/.95/grazing, three quadratic coefficient sets
including uniform, and 20 s / 120 s finite exposures. Total 72 groups /
8,712 evaluated flux points. Across these points maximum absolute discrepancy
is 0.00849637 ppm versus batman 2.5.3 and 0.23867997 ppm versus PyTransit
2.14.0. The independent programs themselves differ by 0.23867997 ppm on
this grid. For the PyTransit comparison, evaluate 11 endpoint-inclusive
subsamples and average manually to match the other two codes; do not
assume library-specific finite exposure sampling conventions match.

These are synthetic numerical geometry comparisons, not evidence that
photometric parameters were measured, that a signal is planetary, or that
the hunter sensitivity/FAP improved. Conditional geometry variants must
be declared as such; they do not represent fitted impact or limb-darkening
posteriors. No confidence level or inference about the true radius is claimed.

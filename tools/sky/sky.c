/*
 * Sky colour from first principles, for the Prayer tab of Samt Qibla.
 *
 * Spectral (360-830 nm, 10 nm) radiance of the clear sky over a spherical Earth, for the sun at altitudes
 * from -24 to +90 degrees: Rayleigh scattering by air (lambda^-4), Mie scattering by haze, ozone absorption
 * (Chappuis band, which is what makes the twilight sky blue), the Earth's shadow, and multiple scattering by
 * the method of Hillaire (2020): second order scattering summed as a geometric series.
 * Atmosphere constants from Bruneton's reference model (ASTM G-173 sun, IUP Bremen ozone at 233 K).
 *
 * Output (stdout): one line per sun altitude and view: alt, view index, then 48 radiances in W m^-2 sr^-1 nm^-1.
 */
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define NL 48
static const double kSun[NL] = {
    1.11776, 1.14259, 1.01249, 1.14716, 1.72765, 1.73054, 1.6887, 1.61253,
    1.91198, 2.03474, 2.02042, 2.02212, 1.93377, 1.95809, 1.91686, 1.8298,
    1.8685, 1.8931, 1.85149, 1.8504, 1.8341, 1.8345, 1.8147, 1.78158, 1.7533,
    1.6965, 1.68194, 1.64654, 1.6048, 1.52143, 1.55622, 1.5113, 1.474, 1.4482,
    1.41018, 1.36775, 1.34188, 1.31429, 1.28303, 1.26758, 1.2367, 1.2082,
    1.18737, 1.14683, 1.12362, 1.1058, 1.07124, 1.04992};
static const double kO3[NL] = {
    1.18e-27, 2.182e-28, 2.818e-28, 6.636e-28, 1.527e-27, 2.763e-27, 5.52e-27,
    8.451e-27, 1.582e-26, 2.316e-26, 3.669e-26, 4.924e-26, 7.752e-26, 9.016e-26,
    1.48e-25, 1.602e-25, 2.139e-25, 2.755e-25, 3.091e-25, 3.5e-25, 4.266e-25,
    4.672e-25, 4.398e-25, 4.701e-25, 5.019e-25, 4.305e-25, 3.74e-25, 3.215e-25,
    2.662e-25, 2.238e-25, 1.852e-25, 1.473e-25, 1.209e-25, 9.423e-26, 7.455e-26,
    6.566e-26, 5.105e-26, 4.15e-26, 4.228e-26, 3.237e-26, 2.451e-26, 2.801e-26,
    2.534e-26, 1.624e-26, 1.465e-26, 2.078e-26, 1.383e-26, 7.105e-27};

static const double R0 = 6360e3, RT = 6360e3 + 120e3, HR = 8000.0, HM = 1200.0, TOP = 120e3;
/* Haze: aerosol optical depth 0.1 at 550 nm with an Angstrom exponent of 1.3, a clear day in southern England. */
static const double MIE_ALB = 0.9, MIE_G = 0.8, GROUND = 0.1, AOD550 = 0.1, ANGSTROM = 1.3;
static double bR[NL], bO[NL], bM[NL];

static void densities(double r, double *dr, double *dm, double *dox) {
    double a = r - R0;
    if (a < 0) a = 0;
    *dr = exp(-a / HR);
    *dm = exp(-a / HM);
    double o = a < 25000 ? a / 15000.0 - 2.0 / 3.0 : -a / 15000.0 + 8.0 / 3.0;
    *dox = o < 0 ? 0 : (o > 1 ? 1 : o);
}

/* Distance along unit d from point p (|p| = r) to the sphere of radius s; -1 if none ahead. */
static double to_sphere(const double p[3], const double d[3], double s, int nearest) {
    double b = p[0] * d[0] + p[1] * d[1] + p[2] * d[2];
    double c = p[0] * p[0] + p[1] * p[1] + p[2] * p[2] - s * s;
    double disc = b * b - c;
    if (disc < 0) return -1;
    double q = sqrt(disc);
    double t1 = -b - q, t2 = -b + q;
    if (nearest) { if (t1 > 0) return t1; if (t2 > 0) return t2; return -1; }
    return t2 > 0 ? t2 : -1;
}

/* Optical depths (air, haze, ozone) from p along d to the top. Returns 0 if the Earth blocks the way. */
static int optical_raw(const double p[3], const double d[3], double od[3]);
static const double SUN_R = 0.004675;   /* the sun's angular radius, radians */
/* Sunlight reaching p: transmittance along the sun's centre, or along a ray just above the Earth's limb when the centre
   is hidden, times the fraction of the disc above the limb. */
static double sunlight(const double p[3], const double sun[3], double od[3]) {
    double r = sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]);
    double up[3] = {p[0] / r, p[1] / r, p[2] / r};
    double es = asin(fmax(-1, fmin(1, up[0] * sun[0] + up[1] * sun[1] + up[2] * sun[2])));
    double el = -acos(fmin(1, R0 / r));
    double frac = (es - el) / (2 * SUN_R) + 0.5;
    if (frac <= 0) return 0;
    if (frac > 1) frac = 1;
    double d[3] = {sun[0], sun[1], sun[2]};
    if (es < el + 0.0002) {
        /* lift the ray to just above the limb, in the plane of up and the sun */
        double h[3] = {sun[0] - up[0] * sin(es), sun[1] - up[1] * sin(es), sun[2] - up[2] * sin(es)};
        double hn = sqrt(h[0] * h[0] + h[1] * h[1] + h[2] * h[2]);
        if (hn < 1e-9) return 0;
        double e2 = el + 0.0002;
        for (int k = 0; k < 3; k++) d[k] = h[k] / hn * cos(e2) + up[k] * sin(e2);
    }
    if (!optical_raw(p, d, od)) return 0;
    return frac;
}
static int optical(const double p[3], const double d[3], double od[3]) { return optical_raw(p, d, od); }
static int optical_raw(const double p[3], const double d[3], double od[3]) {
    od[0] = od[1] = od[2] = 0;
    double hit = to_sphere(p, d, R0, 1);
    if (hit > 0) return 0;
    double tex = to_sphere(p, d, RT, 0);
    if (tex <= 0) return 1;
    double tstar = -(p[0] * d[0] + p[1] * d[1] + p[2] * d[2]);  /* closest approach to the centre */
    double segs[2][2];
    int ns = 0;
    if (tstar > 0 && tstar < tex) { segs[ns][0] = tstar; segs[ns][1] = 0; ns++; segs[ns][0] = tstar; segs[ns][1] = tex; ns++; }
    else { segs[ns][0] = 0; segs[ns][1] = tex; ns++; }
    const int N = 128;
    for (int s = 0; s < ns; s++) {
        double a = segs[s][0], b = segs[s][1];
        double prev = a, pr = 0, pm = 0, po = 0;
        for (int i = 0; i <= N; i++) {
            double u = (double)i / N;
            double t = a + (b - a) * u * u;          /* dense near the start of each segment (the low point) */
            double q[3] = {p[0] + t * d[0], p[1] + t * d[1], p[2] + t * d[2]};
            double r = sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2]);
            double dr, dm, dx;
            densities(r, &dr, &dm, &dx);
            if (i > 0) {
                double dt = fabs(t - prev);
                od[0] += 0.5 * (dr + pr) * dt;
                od[1] += 0.5 * (dm + pm) * dt;
                od[2] += 0.5 * (dx + po) * dt;
            }
            prev = t; pr = dr; pm = dm; po = dx;
        }
    }
    return 1;
}

static void trans(const double od[3], double T[NL]) {
    for (int l = 0; l < NL; l++) T[l] = exp(-(bR[l] * od[0] + bM[l] * od[1] + bO[l] * od[2]));
}

/* --- multiple scattering table: Psi(altitude, cos sun zenith) per unit sun irradiance (Hillaire 2020) --- */
#define MA 56
#define MU 128
static double Psi[MA][MU][NL];
static double alt_of(int i) { double u = (double)i / (MA - 1); return TOP * u * u; }
static double mu_of(int j) { return -1.0 + 2.0 * j / (MU - 1); }

static void build_ms(void) {
    const int ND = 64, NS = 40;
    double dirs[64][3];
    for (int k = 0; k < ND; k++) {   /* Fibonacci sphere */
        double z = 1 - (k + 0.5) * 2.0 / ND, rr = sqrt(1 - z * z), ph = k * M_PI * (3 - sqrt(5.0));
        dirs[k][0] = rr * cos(ph); dirs[k][1] = rr * sin(ph); dirs[k][2] = z;
    }
    for (int i = 0; i < MA; i++) for (int j = 0; j < MU; j++) {
        double r = R0 + alt_of(i) + 1.0;
        double p[3] = {0, 0, r};
        double mus = mu_of(j);
        double sun[3] = {sqrt(fmax(0, 1 - mus * mus)), 0, mus};
        double L2[NL] = {0}, F[NL] = {0};
        for (int k = 0; k < ND; k++) {
            double *d = dirs[k];
            double tg = to_sphere(p, d, R0, 1);
            double tend = tg > 0 ? tg : to_sphere(p, d, RT, 0);
            if (tend <= 0) continue;
            double Tv[NL], Lp[NL] = {0}, Fp[NL] = {0};
            for (int l = 0; l < NL; l++) Tv[l] = 1;
            double prev = 0;
            for (int s = 1; s <= NS; s++) {
                double u = (s - 0.5) / NS, t = tend * u * u;
                double t2 = tend * ((double)s / NS) * ((double)s / NS);
                double dt = t2 - prev; prev = t2;
                double q[3] = {p[0] + t * d[0], p[1] + t * d[1], p[2] + t * d[2]};
                double rq = sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2]);
                double dr, dm, dx;
                densities(rq, &dr, &dm, &dx);
                double od[3], Ts[NL];
                double lit = sunlight(q, sun, od);
                if (lit > 0) { trans(od, Ts); for (int l = 0; l < NL; l++) Ts[l] *= lit; } else for (int l = 0; l < NL; l++) Ts[l] = 0;
                for (int l = 0; l < NL; l++) {
                    double ss = bR[l] * dr + bM[l] * MIE_ALB * dm;
                    double ext = bR[l] * dr + bM[l] * dm + bO[l] * dx;
                    double step = exp(-ext * dt);
                    /* in-scattered with an isotropic phase, integrated over the step analytically */
                    double integ = ext > 0 ? (1 - step) / ext : dt;
                    Lp[l] += Tv[l] * ss * Ts[l] / (4 * M_PI) * integ;
                    Fp[l] += Tv[l] * ss * integ;
                    Tv[l] *= step;
                }
            }
            if (tg > 0) {   /* lit Lambertian ground */
                double g[3] = {p[0] + tg * d[0], p[1] + tg * d[1], p[2] + tg * d[2]};
                double rg = sqrt(g[0] * g[0] + g[1] * g[1] + g[2] * g[2]);
                double up[3] = {g[0] / rg, g[1] / rg, g[2] / rg};
                double cs = up[0] * sun[0] + up[1] * sun[1] + up[2] * sun[2];
                if (cs > 0) {
                    double od[3], Ts[NL];
                    double g2[3] = {g[0] + up[0], g[1] + up[1], g[2] + up[2]};
                    if (optical(g2, sun, od)) {
                        trans(od, Ts);
                        for (int l = 0; l < NL; l++) Lp[l] += Tv[l] * Ts[l] * cs * GROUND / M_PI;
                    }
                }
            }
            for (int l = 0; l < NL; l++) { L2[l] += Lp[l] / ND; F[l] += Fp[l] / ND; }
        }
        /* L2 and F are averages over the sphere, which is the integral with the isotropic phase 1/(4 pi).
           Every further order repeats F, so all orders together are L2 (1 + F + F^2 + ...) = L2 / (1 - F). */
        for (int l = 0; l < NL; l++) Psi[i][j][l] = L2[l] / (1 - fmin(0.999, F[l]));
    }
}

static void ms_lookup(double alt, double mus, double out[NL]) {
    double u = sqrt(fmax(0, fmin(1, alt / TOP))) * (MA - 1);
    int i = (int)u; if (i >= MA - 1) i = MA - 2; double fu = u - i;
    double v = (mus + 1) / 2 * (MU - 1);
    int j = (int)v; if (j < 0) j = 0; if (j >= MU - 1) j = MU - 2; double fv = v - j;
    if (fv < 0) fv = 0; if (fv > 1) fv = 1;
    for (int l = 0; l < NL; l++)
        out[l] = (1 - fu) * ((1 - fv) * Psi[i][j][l] + fv * Psi[i][j + 1][l]) + fu * ((1 - fv) * Psi[i + 1][j][l] + fv * Psi[i + 1][j + 1][l]);
}

static double phase_r(double c) { return 3.0 / (16 * M_PI) * (1 + c * c); }
static double phase_m(double c) {   /* Cornette-Shanks */
    double g = MIE_G, k = 3.0 / (8 * M_PI) * (1 - g * g) / (2 + g * g);
    return k * (1 + c * c) / pow(1 + g * g - 2 * g * c, 1.5);
}

/* Radiance seen from sea level looking at elevation el, azimuth az from the sun, for the sun at altitude sa (degrees). */
static void radiance(double sa, double el, double az, double L[NL]) {
    double s = sa * M_PI / 180, e = el * M_PI / 180, a = az * M_PI / 180;
    double sun[3] = {cos(s), 0, sin(s)};
    double v[3] = {cos(e) * cos(a), cos(e) * sin(a), sin(e)};
    double p[3] = {0, 0, R0 + 2.0};
    double tend = to_sphere(p, v, RT, 0);
    double nu = sun[0] * v[0] + sun[1] * v[1] + sun[2] * v[2];
    double pr = phase_r(nu), pm = phase_m(nu);
    double Tv[NL];
    for (int l = 0; l < NL; l++) { Tv[l] = 1; L[l] = 0; }
    const int N = 900;
    double prev = 0;
    for (int k = 1; k <= N; k++) {
        double u = (k - 0.5) / N, t = tend * u * u;
        double t2 = tend * ((double)k / N) * ((double)k / N), dt = t2 - prev; prev = t2;
        double q[3] = {p[0] + t * v[0], p[1] + t * v[1], p[2] + t * v[2]};
        double rq = sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2]);
        double up[3] = {q[0] / rq, q[1] / rq, q[2] / rq};
        double mus = up[0] * sun[0] + up[1] * sun[1] + up[2] * sun[2];
        double dr, dm, dx;
        densities(rq, &dr, &dm, &dx);
        double od[3], Ts[NL], ms[NL];
        double lit = sunlight(q, sun, od);
        if (lit > 0) { trans(od, Ts); for (int l = 0; l < NL; l++) Ts[l] *= lit; } else for (int l = 0; l < NL; l++) Ts[l] = 0;
        ms_lookup(rq - R0, mus, ms);
        for (int l = 0; l < NL; l++) {
            double sr = bR[l] * dr, sm = bM[l] * MIE_ALB * dm;
            double ext = bR[l] * dr + bM[l] * dm + bO[l] * dx;
            double step = exp(-ext * dt);
            double integ = ext > 0 ? (1 - step) / ext : dt;
            double src = (sr * pr + sm * pm) * Ts[l] + (sr + sm) * ms[l];
            L[l] += Tv[l] * src * kSun[l] * integ;
            Tv[l] *= step;
        }
    }
}

int main(int argc, char **argv) {
    for (int l = 0; l < NL; l++) {
        double lam = (360 + 10 * l) * 1e-3;
        bR[l] = 1.24062e-6 * pow(lam, -4);
        bO[l] = 300.0 * 2.687e20 / 15000.0 * kO3[l];
        bM[l] = AOD550 / HM * pow(lam / 0.55, -ANGSTROM);
    }
    build_ms();
    fprintf(stderr, "multiple scattering table done\n");
    /* views: 0 zenith, 1 toward the sun at 30 deg, 2 toward the sun's side horizon (3 deg up, 35 deg from the sun),
       3 the opposite horizon (3 deg up, 180 deg from the sun) */
    const double views[4][2] = {{90, 0}, {25, 60}, {3, 35}, {3, 180}};
    for (int k = 0; k <= 228; k++) {
        double sa = -24.0 + 0.5 * k;
        for (int vi = 0; vi < 4; vi++) {
            double L[NL];
            radiance(sa, views[vi][0], views[vi][1], L);
            printf("%.2f %d", sa, vi);
            for (int l = 0; l < NL; l++) printf(" %.6e", L[l]);
            printf("\n");
        }
    }
    return 0;
}

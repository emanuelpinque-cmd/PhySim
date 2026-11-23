package Game;

import java.awt.geom.Path2D;

// Kepler orbit (ellipse or hyperbola) from a position and a speed relative to
// the body being orbited, with mu = G * M. Only for drawing the map: the real
// motion is always PhySim's n-body simulation.
public class Orbit {
    public final double a, e, argPe, p, mu;

    public Orbit(double rx, double ry, double vx, double vy, double mu) {
        this.mu = mu;
        double r = Math.hypot(rx, ry), v2 = vx * vx + vy * vy;
        double h = rx * vy - ry * vx;                     // specific angular momentum
        double rv = rx * vx + ry * vy;
        double ex = ((v2 - mu / r) * rx - rv * vx) / mu;  // eccentricity vector
        double ey = ((v2 - mu / r) * ry - rv * vy) / mu;
        e = Math.hypot(ex, ey);
        argPe = Math.atan2(ey, ex);
        p = h * h / mu;                                    // semi-latus rectum
        a = 1.0 / (2.0 / r - v2 / mu);                     // < 0 for a hyperbola
    }

    public boolean bound() { return e < 1; }

    public double periapsis() { return p / (1 + e); }

    public double apoapsis() { return bound() ? p / (1 - e) : Double.POSITIVE_INFINITY; }

    // the orbit as a path around (cx, cy), cut where it leaves maxR (sphere of influence)
    public Path2D.Double path(double cx, double cy, double maxR, int n) {
        Path2D.Double path = new Path2D.Double();
        double limit = bound() ? Math.PI : Math.acos(-1 / e) - 1e-3;
        boolean pen = false;
        for (int i = 0; i <= n; i++) {
            double nu = -limit + 2 * limit * i / n;
            double r = p / (1 + e * Math.cos(nu));
            if (r <= 0 || r > maxR) {
                pen = false;
                continue;
            }
            double x = cx + r * Math.cos(nu + argPe), y = cy + r * Math.sin(nu + argPe);
            if (pen) path.lineTo(x, y);
            else path.moveTo(x, y);
            pen = true;
        }
        return path;
    }

    // point at true anomaly nu (0 = periapsis, PI = apoapsis)
    public double[] point(double cx, double cy, double nu) {
        double r = p / (1 + e * Math.cos(nu));
        return new double[]{cx + r * Math.cos(nu + argPe), cy + r * Math.sin(nu + argPe)};
    }
}

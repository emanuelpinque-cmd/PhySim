package Sim;

// A straight segment from (x1, y1) to (x2, y2). Polygons are built from lines,
// and all polygon collision math is done with them: where two lines cross,
// and which point of a line is closest to a point.
public class Line {
    public double x1, y1, x2, y2;

    public Line(double x1, double y1, double x2, double y2) {
        this.x1 = x1;
        this.y1 = y1;
        this.x2 = x2;
        this.y2 = y2;
    }

    // 2D cross product (z of the 3D cross product)
    static double cross(double ax, double ay, double bx, double by) { return ax * by - ay * bx; }

    // Intersection of segments P1-P2 and Q1-Q2.
    // P = P1 + t (P2 - P1), Q = Q1 + u (Q2 - Q1); they meet if 0 <= t, u <= 1.
    // Writes the point into out[0..1] and returns true if they cross.
    static boolean intersect(double p1x, double p1y, double p2x, double p2y,
                             double q1x, double q1y, double q2x, double q2y, double[] out) {
        double rx = p2x - p1x, ry = p2y - p1y;
        double sx = q2x - q1x, sy = q2y - q1y;
        double denom = cross(rx, ry, sx, sy);
        if (Math.abs(denom) < 1e-9f) return false;          // parallel lines
        double qpx = q1x - p1x, qpy = q1y - p1y;
        double t = cross(qpx, qpy, sx, sy) / denom;
        double u = cross(qpx, qpy, rx, ry) / denom;
        if (t < 0 || t > 1 || u < 0 || u > 1) return false;
        out[0] = p1x + t * rx;
        out[1] = p1y + t * ry;
        return true;
    }

    // Point of segment A-B closest to P, written into out[0..1]; returns the squared distance.
    static double closestPoint(double ax, double ay, double bx, double by, double px, double py, double[] out) {
        double dx = bx - ax, dy = by - ay;
        double len2 = dx * dx + dy * dy;
        double t = len2 == 0 ? 0 : ((px - ax) * dx + (py - ay) * dy) / len2;
        t = Math.max(0, Math.min(1, t));
        out[0] = ax + t * dx;
        out[1] = ay + t * dy;
        double ex = px - out[0], ey = py - out[1];
        return ex * ex + ey * ey;
    }

    public boolean intersect(Line o, double[] out) {
        return intersect(x1, y1, x2, y2, o.x1, o.y1, o.x2, o.y2, out);
    }
}

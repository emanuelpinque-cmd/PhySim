package Sim;

// Where two shapes touch, computed only from the PREVIOUS state of both
// (prevX, prevY, prevAngle), so both sides get exactly the same contact and
// the forces are exactly opposite (Newton's third law), even in parallel.
// Each force owns its Contact, nothing is shared between threads.
public class Contact {
    public double px, py;     // contact point
    public double nx, ny;     // unit normal
    public double depth;      // penetration along the normal

    final double[] tmp = new double[2];
    final double[] ptsX = new double[32];
    final double[] ptsY = new double[32];

    // Circle vs polygon. Normal points from the polygon toward the circle.
    public boolean circlePolygon(Circle c, Polygon p) {
        double qx = c.prevX, qy = c.prevY, r = c.radius;
        if (qx < p.minX - r || qx > p.maxX + r || qy < p.minY - r || qy > p.maxY + r) return false;

        // closest point of the polygon's boundary (its lines) to the center
        int n = p.wx.length;
        double best = Double.MAX_VALUE, cx = 0, cy = 0;
        int bestEdge = 0;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            double d2 = Line.closestPoint(p.wx[i], p.wy[i], p.wx[j], p.wy[j], qx, qy, tmp);
            if (d2 < best) { best = d2; cx = tmp[0]; cy = tmp[1]; bestEdge = i; }
        }
        double d = (double) Math.sqrt(best);
        boolean inside = p.contains(qx, qy);
        if (!inside && d >= r) return false;

        if (d > 1e-6f) {
            // outside: from the boundary to the center; inside: from the center to the boundary
            nx = inside ? (cx - qx) / d : (qx - cx) / d;
            ny = inside ? (cy - qy) / d : (qy - cy) / d;
        } else {
            // center exactly on a line: use that line's outward normal
            int j = (bestEdge + 1) % n;
            double ex = p.wx[j] - p.wx[bestEdge], ey = p.wy[j] - p.wy[bestEdge];
            double len = (double) Math.sqrt(ex * ex + ey * ey);
            nx = ey / len;
            ny = -ex / len;
        }
        depth = inside ? r + d : r - d;
        px = cx;
        py = cy;
        return true;
    }

    // Polygon vs polygon (convex). Normal points from a toward b.
    // 1. Intersect every line of a with every line of b.
    // 2. The two crossing points farthest apart form the "chord" of the overlap;
    //    the normal is perpendicular to it.
    // 3. The overlap region is itself a convex polygon whose corners are exactly:
    //    the crossing points + the vertices of a inside b + the vertices of b inside a.
    //    The force acts at its centroid, and depth = overlap area / chord length
    //    (the average thickness). If one side sinks deeper, the centroid moves
    //    toward it and the torque straightens the body.
    public boolean polygonPolygon(Polygon a, Polygon b) {
        if (a.maxX < b.minX || b.maxX < a.minX || a.maxY < b.minY || b.maxY < a.minY) return false;
        int na = a.wx.length, nb = b.wx.length, count = 0;
        for (int i = 0; i < na; i++) {
            int i2 = (i + 1) % na;
            for (int j = 0; j < nb; j++) {
                int j2 = (j + 1) % nb;
                if (count < ptsX.length && Line.intersect(a.wx[i], a.wy[i], a.wx[i2], a.wy[i2],
                        b.wx[j], b.wy[j], b.wx[j2], b.wy[j2], tmp)) {
                    ptsX[count] = tmp[0];
                    ptsY[count] = tmp[1];
                    count++;
                }
            }
        }
        if (count < 2) return false;

        // chord: the two crossing points farthest apart
        int ia = 0, ib = 1;
        double far = -1;
        for (int i = 0; i < count; i++) {
            for (int j = i + 1; j < count; j++) {
                double dx = ptsX[j] - ptsX[i], dy = ptsY[j] - ptsY[i];
                double d2 = dx * dx + dy * dy;
                if (d2 > far) { far = d2; ia = i; ib = j; }
            }
        }
        double len = (double) Math.sqrt(far);
        if (len < 1e-6f) return false;
        double tx = (ptsX[ib] - ptsX[ia]) / len, ty = (ptsY[ib] - ptsY[ia]) / len;
        nx = -ty;
        ny = tx;
        if (nx * (b.prevX - a.prevX) + ny * (b.prevY - a.prevY) < 0) { nx = -nx; ny = -ny; }

        // corners of the overlap region
        for (int i = 0; i < na && count < ptsX.length; i++) {
            if (b.contains(a.wx[i], a.wy[i])) { ptsX[count] = a.wx[i]; ptsY[count] = a.wy[i]; count++; }
        }
        for (int j = 0; j < nb && count < ptsX.length; j++) {
            if (a.contains(b.wx[j], b.wy[j])) { ptsX[count] = b.wx[j]; ptsY[count] = b.wy[j]; count++; }
        }
        // sort them around their mean, then area and centroid (shoelace)
        double mx = 0, my = 0;
        for (int i = 0; i < count; i++) { mx += ptsX[i]; my += ptsY[i]; }
        mx /= count;
        my /= count;
        for (int i = 1; i < count; i++) {           // insertion sort by angle (few points)
            double x = ptsX[i], y = ptsY[i];
            double ang = Math.atan2(y - my, x - mx);
            int j = i - 1;
            while (j >= 0 && Math.atan2(ptsY[j] - my, ptsX[j] - mx) > ang) {
                ptsX[j + 1] = ptsX[j];
                ptsY[j + 1] = ptsY[j];
                j--;
            }
            ptsX[j + 1] = x;
            ptsY[j + 1] = y;
        }
        double area2 = 0, cx = 0, cy = 0;
        for (int i = 0; i < count; i++) {
            int j = (i + 1) % count;
            double cr = Line.cross(ptsX[i] - mx, ptsY[i] - my, ptsX[j] - mx, ptsY[j] - my);
            area2 += cr;
            cx += (ptsX[i] + ptsX[j] - 2 * mx) * cr;
            cy += (ptsY[i] + ptsY[j] - 2 * my) * cr;
        }
        if (area2 < 1e-9f) return false;
        px = mx + cx / (3 * area2);
        py = my + cy / (3 * area2);
        depth = (area2 / 2) / len;
        return true;
    }
}

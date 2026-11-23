package Sim;

import java.util.ArrayList;
import java.util.HashMap;

// A convex polygon (square, rectangle, triangle, hexagon...) built from its
// vertices or from lines. Unlike a circle it can rotate: it has an angle, an
// angular speed and a moment of inertia, and contact forces apply a torque.
public class Polygon extends ObjectSim {
    // vertices relative to the center of mass, at angle 0 (counter-clockwise)
    float[] lx, ly;
    float angle, omega;
    float prevAngle, prevOmega;
    float inertia;
    public int color = Rgb.of(200, 210, 230);   // data: the graphics engine decides how to use it
    // a hint for graphics engines: draw lines from the center so the spin shows (wheels)
    public boolean showRotation = false;
    // it moves but never turns (e.g. a piston in its cylinder)
    public boolean fixedRotation = false;

    // world vertices and bounding box of the PREVIOUS state; written only in
    // savePrev() (own step), read by the other objects' collision forces
    double[] wx, wy;
    double minX, minY, maxX, maxY;

    // resolution of the integration: SAMPLES x SAMPLES little squares over the bounding box
    public static int SAMPLES = 200;

    public Polygon(float[] xs, float[] ys) { this(xs, ys, 1.0f); }

    public Polygon(float[] xs, float[] ys, float density) {
        super(0.0f, 0.0f);
        int n = xs.length;
        // keep the vertices counter-clockwise (positive signed area)
        float twiceArea = 0;
        for (int i = 0; i < n; i++) twiceArea += (float) Line.cross(xs[i], ys[i], xs[(i + 1) % n], ys[(i + 1) % n]);
        if (twiceArea < 0) {
            xs = reversed(xs);
            ys = reversed(ys);
        }
        this.density = density;
        integrate(xs, ys);
        lx = new float[n];
        ly = new float[n];
        for (int i = 0; i < n; i++) {
            lx[i] = (float) (xs[i] - CoMx);
            ly[i] = (float) (ys[i] - CoMy);
        }
        wx = new double[n];
        wy = new double[n];
        savePrev();
    }

    // Mass, center of mass and moment of inertia by integration: the bounding box
    // is cut into tiny squares, and every square whose center is inside the
    // polygon adds its infinitesimal mass dm = density * dA. Same idea as the
    // center of mass of a Barnes-Hut node (Square): sum(m * x) / sum(m).
    void integrate(float[] xs, float[] ys) {
        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        for (int i = 0; i < xs.length; i++) {
            x0 = Math.min(x0, xs[i]); x1 = Math.max(x1, xs[i]);
            y0 = Math.min(y0, ys[i]); y1 = Math.max(y1, ys[i]);
        }
        double h = Math.max(x1 - x0, y1 - y0) / SAMPLES;
        double dm = density * h * h;
        double m = 0, sx = 0, sy = 0, sr2 = 0;
        for (double x = x0 + h / 2; x < x1; x += h) {
            for (double y = y0 + h / 2; y < y1; y += h) {
                if (!inside(xs, ys, (float) x, (float) y)) continue;
                m += dm;
                sx += dm * x;
                sy += dm * y;
                sr2 += dm * (x * x + y * y);
            }
        }
        mass = (float) m;
        volume = (float) (m / density);
        CoMx = sx / m;
        CoMy = sy / m;
        // I about the origin minus the parallel-axis term = I about the center of mass
        inertia = (float) (sr2 - m * ((sx / m) * (sx / m) + (sy / m) * (sy / m)));
    }

    // even-odd rule (works for any simple polygon, any orientation)
    static boolean inside(float[] xs, float[] ys, float px, float py) {
        boolean in = false;
        for (int i = 0, j = xs.length - 1; i < xs.length; j = i++) {
            if ((ys[i] > py) != (ys[j] > py)
                    && px < (xs[j] - xs[i]) * (py - ys[i]) / (ys[j] - ys[i]) + xs[i]) in = !in;
        }
        return in;
    }

    static float[] reversed(float[] a) {
        float[] r = new float[a.length];
        for (int i = 0; i < a.length; i++) r[i] = a[a.length - 1 - i];
        return r;
    }

    // ---- Factories ----

    public static Polygon rectangle(float cx, float cy, float w, float h, float angleDeg) {
        float[] xs = {-w / 2, w / 2, w / 2, -w / 2};
        float[] ys = {-h / 2, -h / 2, h / 2, h / 2};
        return place(xs, ys, cx, cy, angleDeg);
    }

    public static Polygon square(float cx, float cy, float side, float angleDeg) {
        return rectangle(cx, cy, side, side, angleDeg);
    }

    public static Polygon triangle(float x1, float y1, float x2, float y2, float x3, float y3) {
        return new Polygon(new float[]{x1, x2, x3}, new float[]{y1, y2, y3});
    }

    // regular polygon with n sides (n = 3 triangle, 6 hexagon...)
    public static Polygon regular(float cx, float cy, float radius, int n, float angleDeg) {
        float[] xs = new float[n], ys = new float[n];
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n;
            xs[i] = (float) (radius * Math.cos(a));
            ys[i] = (float) (radius * Math.sin(a));
        }
        return place(xs, ys, cx, cy, angleDeg);
    }

    // from lines that follow each other (the end of one is the start of the next)
    public static Polygon fromLines(Line... lines) {
        float[] xs = new float[lines.length], ys = new float[lines.length];
        for (int i = 0; i < lines.length; i++) {
            xs[i] = (float) lines[i].x1;
            ys[i] = (float) lines[i].y1;
        }
        return new Polygon(xs, ys);
    }

    static Polygon place(float[] xs, float[] ys, float cx, float cy, float angleDeg) {
        float c = (float) Math.cos(Math.toRadians(angleDeg)), s = (float) Math.sin(Math.toRadians(angleDeg));
        float[] px = new float[xs.length], py = new float[ys.length];
        for (int i = 0; i < xs.length; i++) {
            px[i] = cx + xs[i] * c - ys[i] * s;
            py[i] = cy + xs[i] * s + ys[i] * c;
        }
        return new Polygon(px, py);
    }

    // ---- Geometry of the previous state ----

    public Line[] edges() {
        Line[] e = new Line[wx.length];
        for (int i = 0; i < wx.length; i++) {
            int j = (i + 1) % wx.length;
            e[i] = new Line(wx[i], wy[i], wx[j], wy[j]);
        }
        return e;
    }

    // inside the (convex, counter-clockwise) polygon: left of every line
    public boolean contains(double px, double py) {
        int n = wx.length;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            if (Line.cross(wx[j] - wx[i], wy[j] - wy[i], px - wx[i], py - wy[i]) < 0) return false;
        }
        return true;
    }

    // speed of the point (px, py) of this body: v + omega x r
    @Override
    double vxAt(double px, double py) { return prevSpeedX - prevOmega * (py - prevY); }

    @Override
    double vyAt(double px, double py) { return prevSpeedY + prevOmega * (px - prevX); }

    // heavier or lighter (mass and inertia scale with it). Before adding it to a scene.
    public void setDensity(float d) {
        float f = d / density;
        mass *= f;
        inertia *= f;
        density = d;
    }

    public float getAngle() { return angle; }

    public float getInertia() { return inertia; }

    public float getOmega() { return omega; }

    @Override
    double surface() {
        double p = 0;
        for (int i = 0; i < lx.length; i++) {
            int j = (i + 1) % lx.length;
            p += Math.hypot(lx[j] - lx[i], ly[j] - ly[i]);
        }
        return p;
    }

    // vertices relative to the center of mass at angle 0: x0, y0, x1, y1, ...
    public float[] localVertices() {
        float[] v = new float[lx.length * 2];
        for (int i = 0; i < lx.length; i++) {
            v[2 * i] = lx[i];
            v[2 * i + 1] = ly[i];
        }
        return v;
    }

    // teleport the rotation (call it between steps, e.g. from the IO)
    public void setRotation(float angle, float omega) {
        this.angle = angle;
        this.omega = omega;
    }

    // ---- Step ----

    @Override
    public void savePrev() {
        super.savePrev();
        if (lx == null) return;   // called from the ObjectSim constructor
        prevAngle = angle;
        prevOmega = omega;
        float c = (float) Math.cos(angle), s = (float) Math.sin(angle);
        minX = minY = Double.MAX_VALUE;
        maxX = maxY = -Double.MAX_VALUE;
        for (int i = 0; i < lx.length; i++) {
            wx[i] = prevX + lx[i] * c - ly[i] * s;
            wy[i] = prevY + lx[i] * s + ly[i] * c;
            minX = Math.min(minX, wx[i]); maxX = Math.max(maxX, wx[i]);
            minY = Math.min(minY, wy[i]); maxY = Math.max(maxY, wy[i]);
        }
    }

    @Override
    public void updateSpeed(float step) {
        super.updateSpeed(step);
        if (isFixed || fixedRotation) return;
        omega += step * sumTorque / inertia;
    }

    @Override
    public void updatePosition(float step) {
        super.updatePosition(step);
        if (isFixed) return;
        angle += step * omega;
    }

    // Collisions of a polygon: the cells under its bounding box (plus one ring)
    // give the circles (CPColisionForce) and the polygons (PPColisionForce).
    @Override
    public void updateCollisions() {
        if (isFixed || !collidable) {   // a fixed polygon never moves: the others push against it
            contactForces.clear();
            return;
        }
        int x0 = (int) Math.floor(minX / actualGrid.size) - 1, x1 = (int) Math.floor(maxX / actualGrid.size) + 1;
        int y0 = (int) Math.floor(minY / actualGrid.size) - 1, y1 = (int) Math.floor(maxY / actualGrid.size) + 1;
        HashMap<Integer, Force> next = new HashMap<>();
        for (Polygon p : actualGrid.polygonsIn(x0, y0, x1, y1)) {
            if (p == this || (isFixed && p.isFixed) || !p.collidable || noCollide.contains(p)) continue;
            Force f = contactForces.get(p.Objectid);
            if (!(f instanceof PPColisionForce)) f = new PPColisionForce(p, this);
            next.put(p.Objectid, f);
        }
        ArrayList<ObjectSim> near = actualGrid.objectsIn(x0, y0, x1, y1);
        // planets: too big to be found by cell
        for (Circle c : actualScene.bigCircles) {
            if (c.nearBox(minX, minY, maxX, maxY)) near.add(c);
        }
        for (ObjectSim o : near) {
            if (!(o instanceof Circle) || (isFixed && o.isFixed) || !o.collidable || noCollide.contains(o)) continue;
            Force f = contactForces.get(o.Objectid);
            if (!(f instanceof CPColisionForce)) f = new CPColisionForce(o, this);
            next.put(o.Objectid, f);
        }
        contactForces = next;
        for (Force f : contactForces.values()) f.update();
    }
}

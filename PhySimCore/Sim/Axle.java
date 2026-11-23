package Sim;

// An axle (revolute joint) between two bodies: a point of "a" and a point of "b"
// are kept together, but each body can still turn around it. Typical use: a
// car's chassis (a) and a wheel (b) at the wheel's center.
//
// Like every force in PhySim it's a spring + damper (between the two anchor
// points), computed by each body from the PREVIOUS state of both, so the two
// sides are exactly opposite and it runs in parallel. On top of that, the
// rotational versions of the forces, acting on the relative spin of b vs a:
//   motor        LinearForce  -> torque pushing the spin toward motorSpeed, at most motorTorque
//   rotDamping   DampingForce -> torque against the relative spin (bearing friction), makes heat
//   rotSpring    spring       -> torque pulling the relative angle back to restAngle
//   rotFriction  dry friction -> a constant torque against the relative spin (a brake)
// The bodies joined by an axle don't collide with each other.
public class Axle {
    public final ObjectSim a, b;
    // anchor in each body's own frame (relative to its center of mass, at angle 0)
    final double lax, lay, lbx, lby;

    public float stiffness = 20000.0f;   // how rigidly the anchors stay together
    public float damping = 300.0f;
    public float motorTorque = 0.0f;     // 0 = no motor
    public float motorSpeed = 0.0f;      // target relative spin (rad/s), + = counter-clockwise
    public boolean motorOneWay = false;  // it only pushes, never brakes (a starter's freewheel)
    public float rotDamping = 0.0f;
    public float rotSpring = 0.0f;
    // dry friction (a brake): a torque of up to rotFriction against the relative spin,
    // the same at any speed (smoothed below frictionSpeed so the step stays stable)
    public float rotFriction = 0.0f;
    public float frictionSpeed = 1.0f;
    public float restAngle = 0.0f;
    final double angle0;                 // relative angle when created
    public boolean visible = true;       // draw the little circle of the axle

    // the axle goes through the world point (x, y)
    public Axle(ObjectSim a, ObjectSim b, double x, double y) {
        this.a = a;
        this.b = b;
        double[] la = toLocal(a, x, y), lb = toLocal(b, x, y);
        lax = la[0]; lay = la[1];
        lbx = lb[0]; lby = lb[1];
        angle0 = angle(b) - angle(a);
    }

    static double angle(ObjectSim o) { return o instanceof Polygon p ? p.angle : 0; }

    static double prevAngle(ObjectSim o) { return o instanceof Polygon p ? p.prevAngle : 0; }

    static double prevOmega(ObjectSim o) { return o instanceof Polygon p ? p.prevOmega : 0; }

    static double[] toLocal(ObjectSim o, double x, double y) {
        double t = -angle(o), dx = x - o.CoMx, dy = y - o.CoMy;
        return new double[]{dx * Math.cos(t) - dy * Math.sin(t), dx * Math.sin(t) + dy * Math.cos(t)};
    }

    // anchor of body o (local point lx, ly) in the world, from its previous state
    static double[] anchor(ObjectSim o, double lx, double ly, double angle, double x, double y) {
        double c = Math.cos(angle), s = Math.sin(angle);
        return new double[]{x + lx * c - ly * s, y + lx * s + ly * c};
    }

    // where the axle is now (for drawing)
    public double[] position() {
        return anchor(a, lax, lay, angle(a), a.CoMx, a.CoMy);
    }
}

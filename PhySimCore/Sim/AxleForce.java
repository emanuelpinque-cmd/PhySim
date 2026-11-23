package Sim;

// One side of an Axle (each joined body has one). Both sides compute exactly
// the same thing from the previous state, with opposite signs.
public class AxleForce extends Force {
    final Axle j;
    final boolean onA;

    public AxleForce(Axle j, boolean onA) {
        this.j = j;
        this.onA = onA;
    }

    @Override
    public void update() {
        ObjectSim a = j.a, b = j.b;
        double angA = Axle.prevAngle(a), angB = Axle.prevAngle(b);
        double wA = Axle.prevOmega(a), wB = Axle.prevOmega(b);
        double[] pA = Axle.anchor(a, j.lax, j.lay, angA, a.prevX, a.prevY);
        double[] pB = Axle.anchor(b, j.lbx, j.lby, angB, b.prevX, b.prevY);
        double rAx = pA[0] - a.prevX, rAy = pA[1] - a.prevY;
        double rBx = pB[0] - b.prevX, rBy = pB[1] - b.prevY;
        // speed of each anchor: v + omega x r
        double vAx = a.prevSpeedX - wA * rAy, vAy = a.prevSpeedY + wA * rAx;
        double vBx = b.prevSpeedX - wB * rBy, vBy = b.prevSpeedY + wB * rBx;
        double rvx = vAx - vBx, rvy = vAy - vBy;

        // linear part: spring + damper pulling the anchors together (force on a)
        double fx = -j.stiffness * (pA[0] - pB[0]) - j.damping * rvx;
        double fy = -j.stiffness * (pA[1] - pB[1]) - j.damping * rvy;

        // rotational part, on the relative spin w = wB - wA (torque on b)
        double w = wB - wA;
        double tb = 0;
        if (j.motorTorque > 0) {
            // velocity motor: full torque until the spin reaches motorSpeed
            double m = Math.max(-j.motorTorque, Math.min(j.motorTorque, 10.0 * j.motorTorque * (j.motorSpeed - w)));
            if (j.motorOneWay && m * j.motorSpeed < 0) m = 0;   // freewheel: faster than it, it lets go
            tb += m;
        }
        tb -= j.rotDamping * w;
        double friction = j.rotFriction == 0 ? 0 : j.rotFriction * Math.tanh(w / j.frictionSpeed);
        tb -= friction;
        if (j.rotSpring != 0) tb -= j.rotSpring * ((angB - angA) - j.angle0 - j.restAngle);

        if (onA) {
            compX = (float) fx;
            compY = (float) fy;
            torque = (float) (Line.cross(rAx, rAy, fx, fy) - tb);
        } else {
            compX = (float) -fx;
            compY = (float) -fy;
            torque = (float) (Line.cross(rBx, rBy, -fx, -fy) + tb);
        }
        // the dampers turn motion into heat (half each body); the motor is an
        // outside energy source, it doesn't heat
        power = (float) (0.5 * (j.damping * (rvx * rvx + rvy * rvy) + j.rotDamping * w * w + friction * w));
    }
}

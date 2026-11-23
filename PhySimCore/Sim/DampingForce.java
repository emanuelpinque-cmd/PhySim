package Sim;

// Variable damping relative to a reference body: F = -c(h) * (v - v_ref).
// With c(h) = c0 * exp(-h / scaleHeight) for 0 <= h < height, where h is the
// distance to the surface of the reference circle, it works as an atmosphere:
// thick near the ground, thinner with altitude, nothing above "height".
// The energy it removes, c |v - v_ref|^2 per time, is heat: the fraction
// "absorbed" heats the object, the rest goes to the air.
public class DampingForce extends Force {
    ObjectSim reference;
    float c0;
    float height;
    float scaleHeight;
    float absorbed;

    public DampingForce(ObjectSim reference, float c0, float height, float scaleHeight) {
        this(reference, c0, height, scaleHeight, 1.0f);
    }

    public DampingForce(ObjectSim reference, float c0, float height, float scaleHeight, float absorbed) {
        this.reference = reference;
        this.c0 = c0;
        this.height = height;
        this.scaleHeight = scaleHeight;
        this.absorbed = absorbed;
    }

    // damping coefficient at altitude h
    public double coefficient(double h) {
        if (h >= height) return 0.0;
        return c0 * Math.exp(-Math.max(0.0, h) / scaleHeight);
    }

    @Override
    public void update() {
        double dx = applyObj.prevX - reference.prevX, dy = applyObj.prevY - reference.prevY;
        double radius = reference instanceof Circle c ? c.radius : 0.0;
        double c = coefficient(Math.sqrt(dx * dx + dy * dy) - radius);
        double vx = applyObj.prevSpeedX - reference.prevSpeedX, vy = applyObj.prevSpeedY - reference.prevSpeedY;
        compX = (float) (-c * vx);
        compY = (float) (-c * vy);
        power = (float) (absorbed * c * (vx * vx + vy * vy));
    }
}

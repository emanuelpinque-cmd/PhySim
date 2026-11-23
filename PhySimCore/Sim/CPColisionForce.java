package Sim;

// Circle-polygon collision (works for both sides: applied to the circle or
// to the polygon). Same spring + damping as CcColisionForce, but the contact
// comes from the polygon's lines and, on the polygon, it also makes a torque.
public class CPColisionForce extends Force {
    ObjectSim target;
    final Contact contact = new Contact();

    public CPColisionForce(ObjectSim target, ObjectSim applyObj) {
        this.target = target;
        this.applyObj = applyObj;
    }

    @Override
    ObjectSim target() { return target; }

    @Override
    public void update() {
        boolean onCircle = applyObj instanceof Circle;
        Circle circle = (Circle) (onCircle ? applyObj : target);
        Polygon poly = (Polygon) (onCircle ? target : applyObj);
        Scene s = applyObj.actualScene;
        if (!contact.circlePolygon(circle, poly)) {
            touching = false;
            compX = compY = torque = power = 0.0f;
            return;
        }
        touching = true;
        if (sensorContact()) return;
        Contact c = contact;
        // relative speed at the contact point: circle - polygon
        double relX = circle.prevSpeedX - poly.vxAt(c.px, c.py);
        double relY = circle.prevSpeedY - poly.vyAt(c.px, c.py);
        double tx = -c.ny, ty = c.nx;    //tangent vector
        double vn = relX * c.nx + relY * c.ny;
        double vt = relX * tx + relY * ty;
        double spring = s.collisionK * c.depth;
        double magnitud = Math.max(0.0, spring - s.cNormal * vn);   // pushes, never pulls
        double fx = magnitud * c.nx - s.cTangent * vt * tx;
        double fy = magnitud * c.ny - s.cTangent * vt * ty;
        if (onCircle) {
            compX = (float) fx;
            compY = (float) fy;
            torque = 0.0f;
        } else {
            compX = (float) -fx;
            compY = (float) -fy;
            torque = (float) Line.cross(c.px - poly.prevX, c.py - poly.prevY, -fx, -fy);
        }
        power = (float) (0.5 * dissipated(spring, magnitud, vn, vt, s.cTangent)
                + s.conduction * (target.prevTemperature - applyObj.prevTemperature));
    }

    // Mechanical energy per time the contact takes away from the pair: everything
    // the normal force does beyond the (conservative) spring, plus the tangential
    // damping. Always >= 0. It is split in half between both bodies as heat.
    static double dissipated(double spring, double magnitud, double vn, double vt, double cTangent) {
        return -(magnitud - spring) * vn + cTangent * vt * vt;
    }
}

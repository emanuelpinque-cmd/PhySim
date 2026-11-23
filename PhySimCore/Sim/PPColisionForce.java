package Sim;

// Polygon-polygon collision from the intersection of their lines (see
// Contact.polygonPolygon). Both polygons compute the same contact in the same
// order (lower id first), so the two forces are exactly opposite.
public class PPColisionForce extends Force {
    Polygon target;
    final Contact contact = new Contact();

    public PPColisionForce(Polygon target, Polygon applyObj) {
        this.target = target;
        this.applyObj = applyObj;
    }

    @Override
    ObjectSim target() { return target; }

    @Override
    public void update() {
        Polygon me = (Polygon) applyObj;
        boolean meFirst = me.Objectid < target.Objectid;
        Polygon a = meFirst ? me : target, b = meFirst ? target : me;
        Scene s = me.actualScene;
        if (!contact.polygonPolygon(a, b)) {
            touching = false;
            compX = compY = torque = power = 0.0f;
            return;
        }
        touching = true;
        if (sensorContact()) return;
        Contact c = contact;
        // relative speed at the contact point: b - a
        double relX = b.vxAt(c.px, c.py) - a.vxAt(c.px, c.py);
        double relY = b.vyAt(c.px, c.py) - a.vyAt(c.px, c.py);
        double tx = -c.ny, ty = c.nx;    //tangent vector
        double vn = relX * c.nx + relY * c.ny;
        double vt = relX * tx + relY * ty;
        double spring = s.collisionK * c.depth;
        double magnitud = Math.max(0.0, spring - s.cNormal * vn);   // pushes, never pulls
        // force on b; a gets the opposite
        double fx = magnitud * c.nx - s.cTangent * vt * tx;
        double fy = magnitud * c.ny - s.cTangent * vt * ty;
        if (meFirst) { fx = -fx; fy = -fy; }
        compX = (float) fx;
        compY = (float) fy;
        torque = (float) Line.cross(c.px - me.prevX, c.py - me.prevY, fx, fy);
        power = (float) (0.5 * CPColisionForce.dissipated(spring, magnitud, vn, vt, s.cTangent)
                + s.conduction * (target.prevTemperature - me.prevTemperature));
    }
}

package Sim;

public abstract class Force {
    float compX = 0.0f;
    float compY = 0.0f;
    // torque around the center of mass of applyObj (only polygons rotate)
    float torque = 0.0f;
    // heat flowing into applyObj (energy per time): the mechanical energy this
    // force removes (damping), plus heat conducted from a touching body
    float power = 0.0f;
    ObjectSim applyObj;
    // collision forces: is it touching its target in this step? (for OnCollision)
    boolean touching = false;

    // the other object of a collision force (null for the rest)
    ObjectSim target() { return null; }

    // a contact with a sensor is only noticed: no force, no heat
    boolean sensorContact() {
        ObjectSim t = target();
        if (!applyObj.sensor && (t == null || !t.sensor)) return false;
        compX = compY = torque = power = 0.0f;
        return true;
    }

    public abstract void update();
}

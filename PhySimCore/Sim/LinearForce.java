package Sim;

public class LinearForce extends Force {
    public LinearForce(float compX, float compY) {
        this.compX = compX;
        this.compY = compY;
    }

    // a constant force that someone outside can change (e.g. a thruster);
    // torque != 0 turns the object around its center of mass (e.g. reaction wheels)
    public void set(float fx, float fy, float torque) {
        compX = fx;
        compY = fy;
        this.torque = torque;
    }

    @Override
    public void update() {}
}

package Sim;

// Gravity toward the center of mass of a quadtree node (Barnes-Hut).
public class VirtualGravityForce extends Force {
    double x;
    double y;
    double virtualMass;
    double G;
    static final float minDist2 = 0.4f * 0.4f;

    public VirtualGravityForce(double x, double y, double G, double virtualMass) {
        set(x, y, G, virtualMass);
    }

    // the same object is reused each step instead of creating a new one
    void set(double x, double y, double G, double virtualMass) {
        this.x = x;
        this.y = y;
        this.G = G;
        this.virtualMass = virtualMass;
    }

    @Override
    public void update() {
        double dx = x - applyObj.prevX;
        double dy = y - applyObj.prevY;
        double r2 = dx * dx + dy * dy;
        if (r2 < minDist2) {
            compX = 0.0f;
            compY = 0.0f;
            return;
        }
        double r = Math.sqrt(r2);
        double magnitud = G * applyObj.mass * virtualMass / r2;
        compX = (float) (magnitud * (dx / r));
        compY = (float) (magnitud * (dy / r));
    }
}

package Sim;

// Direct gravity, no optimization: the pull of EVERY other object, N^2 in total.
// Exact, so it's the right choice for a few bodies (a solar system); for many
// particles use Barnes-Hut (gravityOpt). Reads only the previous state of the
// others and writes only its own components, so it runs in parallel inside
// ForceProcess like any other force.
public class GravityForce extends Force {
    @Override
    public void update() {
        Scene s = applyObj.actualScene;
        double fx = 0, fy = 0;
        double px = applyObj.prevX, py = applyObj.prevY, m = applyObj.mass;
        for (ObjectSim o : s.objects.values()) {
            if (o == applyObj) continue;
            double dx = o.prevX - px, dy = o.prevY - py;
            double r2 = dx * dx + dy * dy;
            if (r2 == 0) continue;
            double f = s.G * m * o.mass / (r2 * Math.sqrt(r2));
            fx += f * dx;
            fy += f * dy;
        }
        compX = (float) fx;
        compY = (float) fy;
    }
}

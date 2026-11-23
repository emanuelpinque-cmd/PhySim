package Game;

import IO.BodyState;
import IO.SimIO;
import IO.Snapshot;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;

// Builds the solar system and the rocket THROUGH THE IO (it never touches the
// engine) and answers questions about it from the IO's snapshots.
//
// Scale: 1 unit = 1 meter, about 1/10 of KSP's. Planet masses are tiny next to
// the Sun's (Earth/Sun = 3e-5, like Kerbin/Kerbol) and moons sit well inside
// their planet's Hill sphere, so the n-body system is stable.
public class SolarSystem {
    public static final float G = 1.0f;

    // rocket: a 3 x 12 m rectangle; the engine is a LinearForce along its axis
    public static final float ROCKET_W = 3, ROCKET_H = 12, ROCKET_MASS = 10;
    public static final float MAX_THRUST = 160;      // 1.6 g on Earth
    public static final float MAX_TORQUE = 80;       // reaction wheels
    public static final float BURN_TIME = 190;       // seconds at full throttle (~3000 m/s of delta-v)

    // heat: specific heat, Newton cooling, ambient; share of the drag energy the rocket absorbs
    public static final float SPECIFIC_HEAT = 10, COOLING = 0.067f, AMBIENT = 300, ABSORBED = 0.08f;
    public static final double MAX_TEMPERATURE = 2400;   // the rocket burns up above this

    public final SimIO io;
    public final ArrayList<Body> bodies = new ArrayList<>();
    public Body sun, earth;
    public int rocket, thruster;
    final HashMap<Body, double[]> initial = new HashMap<>();

    public SolarSystem() {
        // G, dt, collision stiffness / normal damping / tangential damping
        io = new SimIO(G, 0.01f, 5000, 150, 80);
        io.setHeat(SPECIFIC_HEAT, COOLING, AMBIENT);

        //            name       parent  distance  angle  radius   mass     color / sky / atmosphere c0, top, scale height
        sun = star("Sun", 6.0e6f, 1.2e15f, new Color(255, 214, 102));
        planet("Venus", sun, 8.4e7, 40, 55000, 2.7e10f, new Color(226, 196, 140), new Color(220, 170, 90), 3.0f, 9000, 1500);
        earth = planet("Earth", sun, 1.2e8, 0, 60000, 3.53e10f, new Color(60, 120, 210), new Color(110, 170, 255), 1.0f, 7000, 1000);
        planet("Moon", earth, 6.0e5, 90, 15000, 3.6e8f, new Color(170, 170, 175), null, 0, 0, 1);
        planet("Mars", sun, 1.8e8, 120, 32000, 3.8e9f, new Color(200, 90, 60), new Color(210, 140, 110), 0.2f, 4000, 800);
        planet("Jupiter", sun, 5.0e8, 220, 300000, 2.16e12f, new Color(210, 170, 120), new Color(220, 190, 150), 2.0f, 30000, 6000);

        // the rocket on Earth's launch pad (on top of the planet)
        double[] e = initial.get(earth);
        rocket = io.addRectangle(e[0], e[1] + earth.radius() + ROCKET_H / 2 + 0.05, ROCKET_W, ROCKET_H, 0, ROCKET_MASS, e[2], e[3]);
        thruster = io.addThruster(rocket);
        for (Body b : bodies) {
            if (b.hasAtmosphere()) io.addAtmosphere(rocket, b.handle(), b.atmoC0(), b.atmoHeight(), b.atmoScale(), ABSORBED);
        }
        io.start();
    }

    Body star(String name, float radius, float mass, Color color) {
        int h = io.addCircle(0, 0, radius, mass, 0, 0, true);
        Body b = new Body(name, h, null, radius, mass, color, null, 0, 0, 1);
        bodies.add(b);
        initial.put(b, new double[]{0, 0, 0, 0});
        return b;
    }

    // circular orbit of radius "distance" around "parent", starting at angleDeg
    Body planet(String name, Body parent, double distance, double angleDeg, float radius, float mass,
                Color color, Color sky, float atmoC0, float atmoHeight, float atmoScale) {
        double[] p = initial.get(parent);
        double a = Math.toRadians(angleDeg);
        double v = Math.sqrt(G * parent.mass() / distance);
        double x = p[0] + distance * Math.cos(a), y = p[1] + distance * Math.sin(a);
        double vx = p[2] - v * Math.sin(a), vy = p[3] + v * Math.cos(a);
        int h = io.addCircle(x, y, radius, mass, vx, vy, false);
        Body b = new Body(name, h, parent, radius, mass, color, sky, atmoC0, atmoHeight, atmoScale);
        bodies.add(b);
        initial.put(b, new double[]{x, y, vx, vy});
        return b;
    }

    // ---- Questions answered from a snapshot ----

    // sphere of influence: where this body's gravity dominates over its parent's
    public double soi(Snapshot s, Body b) {
        if (b.parent() == null) return Double.POSITIVE_INFINITY;
        BodyState me = s.get(b.handle()), par = s.get(b.parent().handle());
        double d = Math.hypot(me.x() - par.x(), me.y() - par.y());
        return d * Math.pow(b.mass() / b.parent().mass(), 0.4);
    }

    // the body whose gravity rules at (x, y): the deepest sphere of influence
    public Body dominant(Snapshot s, double x, double y) {
        Body best = sun;
        int bestDepth = 0;
        for (Body b : bodies) {
            BodyState st = s.get(b.handle());
            if (st == null || b.parent() == null) continue;
            if (Math.hypot(x - st.x(), y - st.y()) < soi(s, b)) {
                int depth = 0;
                for (Body p = b; p.parent() != null; p = p.parent()) depth++;
                if (depth > bestDepth) { best = b; bestDepth = depth; }
            }
        }
        return best;
    }

    // orbit of a body state around "around"
    public Orbit orbit(Snapshot s, BodyState o, Body around) {
        BodyState c = s.get(around.handle());
        return new Orbit(o.x() - c.x(), o.y() - c.y(), o.vx() - c.vx(), o.vy() - c.vy(), G * around.mass());
    }

    // put the rocket back on Earth's launch pad, where Earth is now
    public void respawn(Snapshot s) {
        BodyState e = s.get(earth.handle());
        io.setState(rocket, e.x(), e.y() + earth.radius() + ROCKET_H / 2 + 0.05, e.vx(), e.vy());
        io.setRotation(rocket, 0, 0);
        io.setThruster(thruster, 0, 0, 0);
        io.setTemperature(rocket, AMBIENT);
    }
}

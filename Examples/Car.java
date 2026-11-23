import Sim.Axle;
import Sim.Polygon;
import Sim.Rgb;
import Sim.Scene;


// A small car driving over hills: a rectangular chassis and two wheels (24-sided
// polygons, so they can spin) joined by axles. Both axles have a motor (it drives
// the wheels toward a target spin, with a maximum torque) and a little bearing
// friction. The ground is a chain of fixed four-sided polygons following the hills.
public class Car {
    public final Scene scene;
    public final Polygon chassis, rearWheel, frontWheel;
    public final Axle rear, front;

    // ground height at x: flat start, a big hill, a small bump, a dip, rolling
    // hills, a steep hill, and a wall at the end of the world
    static double ground(double x) {
        double y = 14 * Math.exp(-Math.pow((x - 70) / 22, 2))
                + 6 * Math.exp(-Math.pow((x - 150) / 9, 2))
                - 5 * Math.exp(-Math.pow((x - 210) / 18, 2))
                + 18 * Math.exp(-Math.pow((x - 520) / 30, 2));
        if (x > 260 && x < 440) y += 2.5 * Math.sin((x - 260) / 12) * Math.sin(Math.PI * (x - 260) / 180);
        return y;
    }

    public Car() {
        Scene s = new Scene();
        s.setGravity(-9.8f);           // before adding objects: the weight is set in addObject
        s.step = 0.002f;
        s.collisionK = 3000.0f;
        s.cNormal = 30.0f;
        s.cTangent = 150.0f;           // tangential damping = the tires' grip
        s.specificHeat = 1000.0f;      // a car shouldn't glow
        scene = s;

        // ground: one fixed quad per 2 m, 4 m thick
        for (double x = -60; x < 640; x += 2) {
            double y0 = ground(x), y1 = ground(x + 2);
            Polygon q = new Polygon(new float[]{(float) x, (float) (x + 2), (float) (x + 2), (float) x},
                    new float[]{(float) y0, (float) y1, (float) (y1 - 4), (float) (y0 - 4)});
            q.setFixed(true);
            q.color = Rgb.of(90, 120, 70);
            s.addObject(q);
        }

        // walls at both ends
        for (double wx : new double[]{-62, 642}) {
            Polygon wall = Polygon.rectangle((float) wx, (float) (ground(wx) + 15), 4, 38, 0);
            wall.setFixed(true);
            wall.color = Rgb.of(90, 96, 112);
            s.addObject(wall);
        }

        // the car: chassis 7 x 1.6, wheels of radius 1.3 at both ends, below the chassis
        double cx = -40, wheelY = ground(cx) + 1.35, bodyY = wheelY + 1.4;
        chassis = Polygon.rectangle((float) cx, (float) bodyY, 7.0f, 1.6f, 0);
        chassis.color = Rgb.of(210, 70, 60);
        rearWheel = Polygon.regular((float) (cx - 2.6), (float) wheelY, 1.3f, 24, 0);
        frontWheel = Polygon.regular((float) (cx + 2.6), (float) wheelY, 1.3f, 24, 0);
        for (Polygon w : new Polygon[]{rearWheel, frontWheel}) {
            w.color = Rgb.of(40, 40, 45);
            w.showRotation = true;
        }
        s.addObject(chassis);
        s.addObject(rearWheel);
        s.addObject(frontWheel);

        rear = s.addAxle(new Axle(chassis, rearWheel, cx - 2.6, wheelY));
        front = s.addAxle(new Axle(chassis, frontWheel, cx + 2.6, wheelY));
        for (Axle a : new Axle[]{rear, front}) {
            a.motorTorque = 80;        // N·m, at most
            a.motorSpeed = -12;        // rad/s, clockwise = forward (to the right)
            a.rotDamping = 0.5f;       // bearing friction
        }
    }
}

package IO;

import Runner.RealTimeRunner;
import Sim.Circle;
import Sim.DampingForce;
import Sim.LinearForce;
import Sim.ObjectSim;
import Sim.Polygon;
import Sim.Scene;

import java.util.HashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

// The only door between an outside program (a game, a UI, a script) and PhySim.
//
//   program ──commands──▶ SimIO ──IOInputProcess (first task)──▶ Scene
//   program ◀──Snapshot── SimIO ◀──IOOutputProcess (last task)── Scene
//
// The program never touches Scene or ObjectSim. Commands can be sent from any
// thread; they are queued and applied by the runner at the start of the next
// step, so the rule "only the runner modifies the scene" still holds.
// Bodies and forces are referred to by handles (ints) given by SimIO.
public class SimIO {
    final Scene s;
    final RealTimeRunner runner;
    final ConcurrentLinkedQueue<Runnable> commands = new ConcurrentLinkedQueue<>();
    final AtomicInteger nextHandle = new AtomicInteger(1);
    // handle -> object; only used on the runner thread
    final HashMap<Integer, ObjectSim> bodies = new HashMap<>();
    final HashMap<Integer, LinearForce> forces = new HashMap<>();
    volatile Snapshot latest;
    long lastPublish = 0;
    public int publishHz = 120;

    // A new world with exact (direct N^2) gravity between bodies and no "down"
    // gravity; meant for a few bodies (a solar system).
    public SimIO(float G, float step, float collisionK, float cNormal, float cTangent) {
        s = new Scene();
        s.setGravity(0.0f);
        s.G = G;
        s.step = step;
        s.collisionK = collisionK;
        s.cNormal = cNormal;
        s.cTangent = cTangent;
        s.firstTasks.add(new IOInputProcess(this));
        s.lastTasks.add(new IOOutputProcess(this));
        s.setDirectGravity(true);
        runner = new RealTimeRunner(s);
    }

    // The door to an existing scene (any kind: an engine, a vehicle...). Its runner
    // is someone else's; this only adds the input and output tasks.
    public SimIO(Scene scene) {
        s = scene;
        runner = null;
        s.firstTasks.add(new IOInputProcess(this));
        s.lastTasks.add(new IOOutputProcess(this));
        s.buildTasks();
    }

    public void start() {
        Thread t = new Thread(runner, "PhySim runner");
        t.setDaemon(true);
        t.start();
    }

    // ---- Output ----

    // latest picture of the world (null until the first step)
    public Snapshot snapshot() { return latest; }

    void publish(boolean force) {
        long now = System.nanoTime();
        if (!force && now - lastPublish < 1_000_000_000L / publishHz) return;
        lastPublish = now;
        HashMap<Integer, BodyState> out = new HashMap<>();
        for (var e : bodies.entrySet()) {
            ObjectSim o = e.getValue();
            float angle = 0, omega = 0, radius = 0;
            float[] shape = null;
            if (o instanceof Polygon p) {
                angle = p.getAngle();
                omega = p.getOmega();
                shape = p.localVertices();
            } else if (o instanceof Circle c) {
                radius = c.getRadius();
            }
            out.put(e.getKey(), new BodyState(e.getKey(), o.getX(), o.getY(), o.getVX(), o.getVY(),
                    angle, omega, radius, o.getMass(), shape, o.getTemperature()));
        }
        latest = new Snapshot(s.time, s.G, s.timeWarp, runner == null ? 0 : runner.realWarp, s.step, out);
    }

    // ---- Input (any thread) ----

    void applyCommands() {
        Runnable c;
        while ((c = commands.poll()) != null) c.run();
    }

    // a circle; fixed = it never moves (but still attracts)
    public int addCircle(double x, double y, float radius, float mass, double vx, double vy, boolean fixed) {
        int h = nextHandle.getAndIncrement();
        commands.add(() -> {
            Circle c = new Circle(radius, 0, 0);
            c.setMass(mass);
            c.setFixed(fixed);
            add(h, c, x, y, vx, vy);
        });
        return h;
    }

    // a rectangle of size w x h rotated angleDeg (local +y = "up" of the body)
    public int addRectangle(double x, double y, float w, float hgt, float angleDeg, float mass, double vx, double vy) {
        int h = nextHandle.getAndIncrement();
        commands.add(() -> {
            Polygon p = Polygon.rectangle(0, 0, w, hgt, angleDeg);
            p.setMass(mass);
            add(h, p, x, y, vx, vy);
        });
        return h;
    }

    void add(int handle, ObjectSim o, double x, double y, double vx, double vy) {
        o.setState(x, y, vx, vy);
        o.savePrev();       // the grid and the polygon's vertices use the previous state
        s.addObject(o);
        bodies.put(handle, o);
    }

    // a LinearForce attached to a body (e.g. a thruster); returns the force handle
    public int addThruster(int body) {
        int h = nextHandle.getAndIncrement();
        commands.add(() -> {
            LinearForce f = new LinearForce(0.0f, 0.0f);
            bodies.get(body).addForce(f);
            forces.put(h, f);
        });
        return h;
    }

    // set a thruster: force (fx, fy) through the center of mass + a torque
    public void setThruster(int force, float fx, float fy, float torque) {
        commands.add(() -> forces.get(force).set(fx, fy, torque));
    }

    // atmosphere of "planet" acting on "body": DampingForce with c0 at the
    // surface, fading with scaleHeight, gone above height; "absorbed" is the
    // fraction of the energy it removes that heats the body (the rest heats the air)
    public void addAtmosphere(int body, int planet, float c0, float height, float scaleHeight, float absorbed) {
        commands.add(() -> bodies.get(body).addForce(
                new DampingForce(bodies.get(planet), c0, height, scaleHeight, absorbed)));
    }

    // heat model: specific heat (per mass), Newton cooling (per unit of surface), ambient
    public void setHeat(float specificHeat, float coolingCoef, float ambient) {
        commands.add(() -> {
            s.specificHeat = specificHeat;
            s.coolingCoef = coolingCoef;
            s.ambientTemperature = ambient;
        });
    }

    public void setState(int body, double x, double y, double vx, double vy) {
        commands.add(() -> bodies.get(body).setState(x, y, vx, vy));
    }

    public void setTemperature(int body, double t) {
        commands.add(() -> bodies.get(body).setTemperature(t));
    }

    public void setRotation(int body, float angle, float omega) {
        commands.add(() -> ((Polygon) bodies.get(body)).setRotation(angle, omega));
    }

    // a named value the scripts of the scene can read: scene.input(name, ...)
    // (e.g. the throttle of an engine, 0..1)
    public void setInput(String name, float value) { commands.add(() -> s.inputs.put(name, value)); }

    // simulated seconds per real second
    public void setTimeWarp(float warp) { commands.add(() -> s.timeWarp = warp); }

    // integration step (bigger = faster but less precise)
    public void setStep(float dt) { commands.add(() -> s.step = dt); }
}

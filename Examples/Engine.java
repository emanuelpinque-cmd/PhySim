import Sim.Axle;
import Sim.Circle;
import Sim.ObjectSim;
import Sim.Polygon;
import Sim.Scene;
import Script.OnCondition;

import Sim.Rgb;
import java.util.Random;

// A 4-stroke gasoline engine built only from bodies, axles and TRIGGERS (scripts).
//
//   crank (flywheel) --axle-- connecting rod --axle-- piston, inside a cylinder
//
// The physics doesn't know anything about engines; the triggers do the rest:
//  - a cam (OnStep) moves the intake and exhaust valves from the crank angle
//  - an injector (every) brings fuel particles in around the open intake valve;
//    how many depends on the "throttle" input (set from outside through IO)
//  - the spark plug (OnCondition on the crank angle): just after the top dead
//    center the flame becomes visible and collidable, a moment later invisible and
//    non-collidable again. It's a sensor: it notices what it touches, doesn't push
//  - OnCollision(flame, "fuel") and OnCollision("fire", "fuel"): the fuel that
//    touches the flame or a burning particle is removed and, in its place, hot,
//    fast "fire" particles appear (same mass) -> the flame front spreads, the gas
//    pushes the piston down (power stroke)
//  - each fire particle has its own OnTime: a moment later it's burned gas
//    ("smoke", inert)
//  - blowdown (OnCondition): when the exhaust valve opens the burned gas loses most
//    of its speed (its pressure drops into the exhaust pipe), and while it's open
//    the gas near it goes out (exhaust flow, every step)
//  - a starter motor (the axle motor of the crank, with a freewheel) turned off by
//    OnTime, then a button; a battery it drains and an alternator that charges it
//
// Checked: with fuel it speeds up against its load; without fuel (fuelPerCycle = 0)
// the same engine slows down and stops. The energy comes from the explosions.
//
// Crank angle 0 = piston at the top. Cycle of 720° (4π), counter-clockwise:
//   0..π intake  ·  π..2π compression  ·  spark  ·  2π..3π power  ·  3π..4π exhaust
public class Engine {
    // ---- parameters to play with ----
    public static float crankRadius = 3.0f;        // stroke = 2 * crankRadius
    public static float rodLength = 10.0f;
    public static float bore = 9.0f;               // cylinder width
    public static float flywheelDensity = 1.0f;    // heavier = smoother, slower to start
    public static float friction = 3.0f;           // bearing friction of the crank (the engine's load)
    public static int fuelPerCycle = 22;           // fuel particles injected each intake, full throttle
    public static int idleFuel = 10;               // ... with the throttle closed (input "throttle" = 0)
    public static int fragments = 2;               // fire particles each fuel particle becomes
    public static float explosionSpeed = 100.0f;    // speed of the fire particles when they appear
    public static float fireTemperature = 2600.0f;
    public static float fireLife = 0.3f;           // s a particle can ignite fuel; then it's burned gas
    public static float sparkAt = 0.05f;           // rad after the top dead center the spark jumps
    public static float sparkLength = 0.4f;        // rad the flame lasts
    public static float blowdown = 0.25f;          // speed the burned gas keeps when the exhaust opens
    public static float exhaustReach = 1.0f;       // how far from the open exhaust valve the gas is drawn out
    public static float valveLift = 2.2f;          // (the first 0.4 only takes the plug out of the port)
    public static float pistonDensity = 0.15f;     // light piston and rod: small side forces
    public static float starterSpeed = 6.0f;       // rad/s
    public static float starterTorque = 8000.0f;
    public static float starterTime = 1.5f;        // s, then the starter turns off
    public static float starterDrain = 6.0f;       // % of the battery per second of cranking
    public static float alternatorRate = 0.008f;   // % per second per rpm
    public static float alternatorMinRpm = 20.0f;  // below this the alternator gives nothing

    static final double CYCLE = 4 * Math.PI;
    public final Scene scene;
    public Polygon crank, rod, piston, intakeValve, exhaustValve, intakeStem, exhaustStem;
    public Circle flame;
    public Axle mainBearing;
    final Random rnd = new Random(3);
    int fuelThisCycle = 0;
    public int cycles = 0, explosions = 0;
    public boolean starterOn = true;               // the starter is cranking
    public double battery = 100;                   // %

    // geometry (crank center at 0, 0)
    final float pistonH = 2.4f;
    final float yTop = crankRadius + rodLength;        // piston center at the top dead center
    final float headY = yTop + pistonH / 2 + 3.0f;     // bottom of the cylinder head
    final float portTop = headY + 6.5f;
    final float valveT = 0.8f;
    // closed, the valve goes into its port this much (a plug: no seam the gas can squeeze through)
    final float valvePlug = 0.4f;
    final float intakeX = -2.0f, exhaustX = 2.0f, portW = 2.4f;
    final float plateW = portW + 0.4f;     // the valve is a bit wider than its port

    public double rpm() { return crank.getOmega() * 60 / (2 * Math.PI); }

    // where the engine is in its 720° cycle
    public double phase() { return ((crank.getAngle() % CYCLE) + CYCLE) % CYCLE; }

    public String stroke() {
        double p = phase();
        return p < Math.PI ? "intake" : p < 2 * Math.PI ? "compression" : p < 3 * Math.PI ? "power" : "exhaust";
    }

    public Engine() {
        Scene s = new Scene();
        s.setGravity(0.0f);           // the gas is too light for gravity to matter
        s.setCellSize(1.0f);          // small particles: small cells
        s.step = 0.00025f;
        s.timeWarp = 0.5f;            // slow motion
        s.collisionK = 20000.0f;      // stiff: fast particles must not go through thin walls
        s.cNormal = 0.05f;            // almost elastic: the gas keeps its energy (pressure)
        s.cTangent = 0.05f;           // little friction (piston against the walls)
        s.specificHeat = 30.0f;
        s.coolingCoef = 2.5f;         // the walls cool the gas
        scene = s;
        buildEngine(s);
        addScripts(s);
    }

    static Polygon block(float x0, float y0, float x1, float y1, int c) {
        Polygon p = Polygon.rectangle((x0 + x1) / 2, (y0 + y1) / 2, x1 - x0, y1 - y0, 0);
        p.setFixed(true);
        p.color = c;
        return p;
    }

    void buildEngine(Scene s) {
        int metal = Rgb.of(92, 98, 112), dark = Rgb.of(60, 64, 76);
        float half = bore / 2;
        // cylinder walls, from below the piston at the bottom up to the head
        s.addObject(block(-half - 1.2f, crankRadius + 1.2f, -half, headY, metal));
        s.addObject(block(half, crankRadius + 1.2f, half + 1.2f, headY, metal));
        // head: three pieces leaving the two ports (intake left, exhaust right);
        // the middle one holds the spark plug
        s.addObject(block(-half - 1.2f, headY, intakeX - portW / 2, portTop, dark));
        s.addObject(block(intakeX + portW / 2, headY, exhaustX - portW / 2, portTop, dark));
        s.addObject(block(exhaustX + portW / 2, headY, half + 1.2f, portTop, dark));

        // valves: plates under the ports, moved by the cam (fixed bodies driven by a script)
        // (thick enough that two particles can't touch through it)
        intakeValve = block(intakeX - plateW / 2, headY - valveT, intakeX + plateW / 2, headY, Rgb.of(150, 190, 230));
        exhaustValve = block(exhaustX - plateW / 2, headY - valveT, exhaustX + plateW / 2, headY, Rgb.of(230, 160, 120));
        s.addObject(intakeValve);
        s.addObject(exhaustValve);
        // stems: only to see them, they don't collide
        intakeStem = block(intakeX - 0.12f, headY, intakeX + 0.12f, portTop + 1.5f, Rgb.of(150, 190, 230));
        exhaustStem = block(exhaustX - 0.12f, headY, exhaustX + 0.12f, portTop + 1.5f, Rgb.of(230, 160, 120));
        for (Polygon stem : new Polygon[]{intakeStem, exhaustStem}) {
            s.addObject(stem);
            stem.setCollidable(false);
        }

        // spark plug: electrode (only drawn) and the flame (hidden until the spark)
        Polygon electrode = block(-0.2f, headY - 0.35f, 0.2f, headY, Rgb.of(200, 200, 210));
        s.addObject(electrode);
        electrode.setCollidable(false);
        flame = new Circle(1.0f, 0.0f, headY - 0.6f);
        flame.setFixed(true);
        flame.color = Rgb.of(140, 200, 255);
        flame.tag = "flame";
        flame.sensor = true;          // it lights the fuel, it doesn't push it
        s.addObject(flame);
        flame.visible = false;
        flame.setCollidable(false);

        // moving parts. The bearing is an invisible anchor that doesn't collide
        Polygon frame = block(-0.5f, -0.5f, 0.5f, 0.5f, dark);
        s.addObject(frame);
        frame.visible = false;
        frame.setCollidable(false);

        crank = Polygon.regular(0, 0, crankRadius + 0.9f, 24, 0);
        crank.setDensity(flywheelDensity);
        crank.color = Rgb.of(70, 76, 92);
        crank.showRotation = true;
        rod = Polygon.rectangle(0, crankRadius + rodLength / 2, 0.9f, rodLength, 0);
        rod.color = Rgb.of(160, 166, 180);
        piston = Polygon.rectangle(0, yTop, bore - 0.12f, pistonH, 0);
        piston.color = Rgb.of(185, 190, 200);
        piston.tag = "piston";
        rod.setDensity(pistonDensity);
        piston.setDensity(pistonDensity);
        piston.fixedRotation = true;       // slides in the cylinder, never turns
        s.addObject(crank);
        s.addObject(rod);
        s.addObject(piston);

        mainBearing = s.addAxle(new Axle(frame, crank, 0, 0));
        mainBearing.rotDamping = friction;
        s.addAxle(new Axle(crank, rod, 0, crankRadius));        // crank pin
        s.addAxle(new Axle(rod, piston, 0, yTop));              // wrist pin
        mainBearing.visible = false;
    }

    // ---- the scripts ----

    void addScripts(Scene s) {
        // starter motor: turns the crank until the engine fires on its own, then the
        // button (input "starter"). It has a freewheel: it pushes, never brakes
        mainBearing.motorSpeed = starterSpeed;
        mainBearing.motorOneWay = true;
        s.onTime(starterTime, e -> starterOn = false).name = "starter off";
        s.onCondition(() -> scene.input("starter", 0) > 0.5f, e -> starterOn = true).name = "starter button";
        s.onCondition(() -> scene.input("starter", 0) <= 0.5f && scene.time > starterTime, e -> starterOn = false).name = "starter released";

        // battery: the starter drains it; the alternator charges it with the rpm. A weak
        // battery cranks weaker and slower; an empty one doesn't crank at all
        s.onStep(e -> {
            double rpm = Math.abs(rpm());
            if (starterOn) battery -= starterDrain * s.step;
            if (rpm > alternatorMinRpm) battery += alternatorRate * rpm * s.step;
            battery = Math.max(0, Math.min(100, battery));
            double strength = Math.min(1, battery / 30);
            mainBearing.motorTorque = starterOn ? (float) (starterTorque * strength) : 0;
            mainBearing.motorSpeed = (float) (starterSpeed * (0.3 + 0.7 * strength));
        }).name = "battery";

        // cam: lift of each valve from the crank angle (a smooth bump in its stroke)
        s.onStep(e -> {
            double p = phase();
            moveValve(intakeValve, intakeStem, intakeX, lift(p, 0.05, Math.PI + 0.1));
            moveValve(exhaustValve, exhaustStem, exhaustX, lift(p, 3 * Math.PI - 0.8, CYCLE - 0.05));
        }).name = "cam";

        // new cycle: count it and reset the injector
        s.onCondition(() -> phase() < Math.PI / 2, e -> {
            cycles++;
            fuelThisCycle = 0;
        }).name = "new cycle";

        // injector: while the intake valve is open, the mixture comes in around it
        s.every(0, 0.008f, e -> {
            if (lift(phase(), 0.05, Math.PI + 0.1) < 0.3 * valveLift || fuelThisCycle >= fuelNow()) return;
            if (addFuel(e.scene)) fuelThisCycle++;
        }).name = "injector";

        // spark: just after the top dead center of the compression the flame appears
        // (visible and touchable); a bit later it's gone again. Here the fuel burns
        // almost at once, so a spark before the top would push the piston backwards
        s.onCondition(() -> inWindow(2 * Math.PI + sparkAt, 2 * Math.PI + sparkAt + sparkLength), e -> {
            flame.visible = true;
            flame.setCollidable(true);
        }).name = "spark on";
        s.onCondition(() -> !inWindow(2 * Math.PI + sparkAt, 2 * Math.PI + sparkAt + sparkLength), e -> {
            flame.visible = false;
            flame.setCollidable(false);
        }).name = "spark off";

        // combustion: fuel touching the flame, or touching fire, explodes
        // (an OBJECT trigger of the flame, and a STATIC one between tags)
        flame.onCollision("fuel", e -> explode(e.scene, e.other)).name = "ignition";
        s.onCollision("fire", "fuel", e -> explode(e.scene, e.b)).name = "flame front";

        // blowdown: when the exhaust valve opens the pressure of the burned gas drops
        // (it expands into the exhaust pipe): it keeps only a part of its speed.
        // Without this the burned gas is a spring that gives back in the exhaust and
        // compression strokes what it pushed in the power stroke
        s.onCondition(this::exhaustOpen, e -> {
            for (ObjectSim o : e.scene.objects.values()) {
                if (!o.tag.equals("smoke") && !o.tag.equals("fire")) continue;
                o.setSpeed(o.getVX() * blowdown, o.getVY() * blowdown);
            }
        }).name = "blowdown";

        // exhaust flow: while the exhaust valve is open, the burned gas near it goes
        // out into the exhaust pipe (the flow through the valve, not modeled particle
        // by particle). Without it the leftover gas is compressed again every cycle
        OnCondition flow = s.onCondition(this::exhaustOpen, e -> {
            for (ObjectSim o : e.scene.objects.values()) {
                if (!o.tag.equals("smoke") && !o.tag.equals("fire")) continue;
                if (Math.hypot(o.getX() - exhaustX, o.getY() - exhaustValve.getY()) < plateW / 2 + exhaustReach)
                    e.scene.remove(o);
            }
        });
        flow.everyStep = true;
        flow.name = "exhaust flow";
    }

    boolean inWindow(double a, double b) {
        double p = phase();
        return p >= a && p < b;
    }

    public boolean exhaustOpen() { return lift(phase(), 3 * Math.PI - 0.8, CYCLE - 0.05) > valvePlug + 0.1; }

    // fuel of this cycle from the throttle (an IO input, 0..1; full if nobody sets it)
    public int fuelNow() {
        float throttle = Math.max(0, Math.min(1, scene.input("throttle", 1.0f)));
        return Math.round(idleFuel + throttle * (fuelPerCycle - idleFuel));
    }

    // smooth lift between a and b (angles of the cycle; b may go past 4π)
    double lift(double p, double a, double b) {
        if (p < a) p += CYCLE;
        if (p > b) p -= CYCLE;
        if (p < a || p > b) return 0;
        return valveLift * Math.sin(Math.PI * (p - a) / (b - a));
    }

    void moveValve(Polygon valve, Polygon stem, float x, double lift) {
        double y = headY + valvePlug - valveT / 2 - lift;
        double vy = (y - valve.getY()) / scene.step;
        valve.setState(x, y, 0, vy);
        stem.setState(x, y + valveT / 2 + (portTop + 1.5 - headY) / 2, 0, vy);
    }

    boolean addFuel(Scene s) {
        // one side of the valve or the other, just below its edge, going down and out
        int side = fuelThisCycle % 2 == 0 ? -1 : 1;
        float x = intakeX + side * (plateW / 2 + 0.3f);
        float y = (float) intakeValve.getY() - 0.1f + (rnd.nextFloat() - 0.5f) * 0.4f;
        // only where there's room: two particles created overlapping are a compressed
        // spring, its energy would come out of nowhere
        for (ObjectSim o : s.objects.values())
            if (o instanceof Circle && Math.hypot(o.getX() - x, o.getY() - y) < 0.55) return false;
        Circle f = new Circle(0.25f, x, y);
        f.color = Rgb.of(120, 200, 90);
        f.tag = "fuel";
        f.setSpeed(side * (2 + rnd.nextFloat() * 4), -10 - rnd.nextFloat() * 6);
        s.addObject(f);
        leaveThroughPorts(s, f);
        return true;
    }

    // the fuel particle is removed and, in its place, "fragments" hot particles fly out
    void explode(Scene s, ObjectSim fuel) {
        s.remove(fuel);
        explosions++;
        // the fragments fit inside the fuel particle: no new overlap with the
        // neighbors (that would be a hidden spring energy), all the energy of the
        // explosion is explosionSpeed
        double R = 0.25, r = fragments == 1 ? R : R / (1 + 1 / Math.sin(Math.PI / fragments)), d = R - r;
        double a0 = rnd.nextDouble() * 2 * Math.PI;
        for (int k = 0; k < fragments; k++) {
            double a = a0 + 2 * Math.PI * k / fragments;
            Circle c = new Circle((float) r, (float) (fuel.getX() + d * Math.cos(a)), (float) (fuel.getY() + d * Math.sin(a)));
            c.setMass(fuel.getMass() / fragments);   // the mass is kept (and with it the energy of the compression)
            c.color = Rgb.of(255, 140, 40);
            c.tag = "fire";
            c.setTemperature(fireTemperature);
            c.setSpeed(fuel.getVX() + explosionSpeed * Math.cos(a), fuel.getVY() + explosionSpeed * Math.sin(a));
            s.addObject(c);
            // the flame front passes: a moment later it's burned gas, hot but inert
            c.after(fireLife, e -> {
                e.self.tag = "smoke";
                ((Circle) e.self).color = Rgb.of(110, 110, 120);
            });
            leaveThroughPorts(s, c);
        }
    }

    // each particle removes itself when it goes out through the exhaust valve, back
    // up the intake port, or out of the engine (through the gap of the piston)
    void leaveThroughPorts(Scene s, Circle c) {
        c.onCondition(() -> inExhaust(c) || c.getY() > portTop + 0.5
                        || c.getY() < crankRadius || Math.abs(c.getX()) > bore,
                e -> e.scene.remove(e.self));
    }

    // above the top of the open exhaust valve, under its port: it's leaving
    boolean inExhaust(Circle c) {
        return Math.abs(c.getX() - exhaustX) < plateW / 2 && c.getY() > exhaustValve.getY() + valveT / 2 + 0.05;
    }
}

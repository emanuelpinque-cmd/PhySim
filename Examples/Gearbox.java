import Sim.Axle;
import Sim.LinearForce;
import Sim.ObjectSim;
import Sim.Polygon;
import Sim.Scene;
import Script.OnStep;

import Sim.Rgb;

// The drivetrain of the motorcycle, and its picture (an inset like the engine's):
//
//   crank ─[clutch]─ input shaft ─[selected gear pair]─ output shaft ─[chain]─ rear wheel
//
// The input shaft (clutch drum) and the output shaft (sprocket) are real bodies that
// turn, with their own inertia, pinned by axles in this scene. Each link is a
// TRIGGER that puts equal and opposite torques on its two sides, from how much they
// slip (their speeds against the ratio):
//   - clutch: crank <-> input shaft, as hard as the clutch is engaged (manual lever
//     and gear shifts open it; letting it out it slips for a moment)
//   - gear:   input shaft <-> output shaft through the selected pair; in N, none
//   - chain:  output shaft <-> rear wheel (relative to the chassis; the reaction goes
//     to the chassis, where the engine is mounted)
// So everything is really connected both ways: the engine pushes the wheel, and the
// wheel (brakes, hills, the bike's weight) holds the engine back, it can even stall it.
//
// Picture: 4 input gears turn with the input shaft; the 4 output gears mesh with them
// (they turn the opposite way, faster or slower); only the selected pair is locked to
// the output shaft by the selector (red). The clutch basket turns with the crank and
// the drum with the input shaft: you see them slip or turn together.
public class Gearbox {
    // how hard each link holds (torque per rad/s of slip). Kept below the limit of the
    // explicit step for the smallest inertia each one touches
    public static float clutchGrip = 150.0f;
    public static float gearGrip = 300.0f;
    public static float chainGrip = 40.0f;

    public final Scene scene;
    final Moto moto;
    public Polygon inShaft, outShaft;          // the two turning bodies
    Polygon basket, dog;
    final Polygon[] in = new Polygon[5], out = new Polygon[5];
    final double[] rIn = new double[5], rOut = new double[5], x = new double[5];
    double dogX;
    int shown = -1;
    public double clutchTorque, gearTorque, chainTorque;   // last torques (for the HUD)

    static final double D = 2.4;          // distance between the shafts
    static final double SPACING = 3.6;    // between gear pairs
    static final int STEEL = Rgb.of(105, 110, 124), GOLD = Rgb.of(225, 180, 60);

    public Gearbox(Moto m) {
        moto = m;
        Scene s = new Scene();
        s.setGravity(0);
        s.step = m.scene.step;
        scene = s;

        double left = -2 * SPACING - 0.5;
        Moto.piece(s, 4 * (float) SPACING + 1.5f, 0.2f, Rgb.of(80, 84, 96)).setState(0.2, D / 2, 0, 0);
        Moto.piece(s, 4 * (float) SPACING + 1.5f, 0.2f, Rgb.of(80, 84, 96)).setState(-0.2, -D / 2, 0, 0);

        // clutch basket (turns with the crank: placed by the script) and drum (input shaft)
        basket = Polygon.regular((float) left, (float) (D / 2), 1.15f, 18, 0);
        basket.setFixed(true);
        basket.color = Rgb.of(75, 80, 95);
        basket.showRotation = true;
        s.addObject(basket);
        basket.setCollidable(false);
        inShaft = spinner(s, left, D / 2, 0.8, 2.0, Rgb.of(160, 120, 70));
        // sprocket at the other end of the output shaft (the chain goes to the wheel)
        outShaft = spinner(s, 2 * SPACING + 0.3, -D / 2, 0.6, 0.5, Rgb.of(150, 150, 160));

        for (int g = 1; g <= 4; g++) {
            // ratio = crank turns per wheel turn = rOut / rIn, with rIn + rOut = D
            double ratio = Moto.ratios[g];
            rIn[g] = D / (1 + ratio);
            rOut[g] = D * ratio / (1 + ratio);
            x[g] = (g - 2.5) * SPACING;
            in[g] = gear(s, rIn[g], x[g], D / 2);
            out[g] = gear(s, rOut[g], x[g], -D / 2);
        }
        dog = Moto.piece(s, 0.5f, 0.7f, Rgb.of(200, 60, 50));
        dogX = neutralX();
        addLinks(s);
        addPicture(s);
    }

    // a body that turns around a fixed point, with moment of inertia I
    static Polygon spinner(Scene s, double x, double y, double r, double I, int c) {
        Polygon p = Polygon.regular((float) x, (float) y, (float) r, 16, 0);
        p.setDensity((float) (2 * I / (r * r) / p.getMass()));   // mass so that I = m r^2 / 2
        p.color = c;
        p.showRotation = true;
        s.addObject(p);
        p.setCollidable(false);
        Polygon pin = Polygon.rectangle((float) x, (float) y, 0.2f, 0.2f, 0);
        pin.setFixed(true);
        s.addObject(pin);
        pin.setCollidable(false);
        pin.visible = false;
        Axle a = s.addAxle(new Axle(pin, p, x, y));
        a.visible = false;
        return p;
    }

    static Polygon gear(Scene s, double r, double x, double y) {
        Polygon p = Polygon.regular((float) x, (float) y, (float) r, 14, 0);
        p.setFixed(true);
        p.color = STEEL;
        p.showRotation = true;
        s.addObject(p);
        p.setCollidable(false);
        return p;
    }

    double neutralX() { return x[1] - SPACING / 2 - 0.6; }

    // a torque on each of two bodies (equal and opposite through the ratio)
    static LinearForce[] torques(ObjectSim a, ObjectSim b) {
        LinearForce fa = new LinearForce(0, 0), fb = new LinearForce(0, 0);
        a.addForce(fa);
        b.addForce(fb);
        return new LinearForce[]{fa, fb};
    }

    // ---- the links: three triggers ----

    void addLinks(Scene s) {
        Polygon crank = moto.engine.crank, wheel = moto.rearWheel;

        // clutch: crank (ccw +) and input shaft turn the same way
        LinearForce[] c = torques(crank, inShaft);
        s.addTrigger(new OnStep(e -> {
            double slip = crank.getOmega() - inShaft.getOmega();
            clutchTorque = moto.clutch * clutchGrip * slip;
            c[0].set(0, 0, (float) -clutchTorque);
            c[1].set(0, 0, (float) clutchTorque);
        })).name = "clutch";

        // gear: the pair meshes, the shafts turn opposite ways: in = -ratio * out
        LinearForce[] g = torques(inShaft, outShaft);
        s.addTrigger(new OnStep(e -> {
            int n = moto.gearIndex;
            if (n == 0 || moto.shifting) {
                gearTorque = 0;          // N (or between gears): nothing locked
            } else {
                double ratio = Moto.ratios[n];
                double slip = inShaft.getOmega() + ratio * outShaft.getOmega();
                gearTorque = gearGrip * slip;
            }
            double ratio = n == 0 ? 0 : Moto.ratios[n];
            g[0].set(0, 0, (float) -gearTorque);
            g[1].set(0, 0, (float) (-ratio * gearTorque));
        })).name = "gear";

        // chain: output shaft and wheel turn the same way (forward = clockwise). The
        // engine and gearbox are mounted on the chassis: the wheel's spin counts
        // relative to the chassis, and the chain's reaction goes to the chassis (else
        // braking against the engine would spin the chassis instead of the wheel)
        Polygon chassis = moto.chassis;
        LinearForce[] ch = torques(outShaft, wheel);
        LinearForce onChassis = new LinearForce(0, 0);
        chassis.addForce(onChassis);
        s.addTrigger(new OnStep(e -> {
            double slip = outShaft.getOmega() - (wheel.getOmega() - chassis.getOmega());
            chainTorque = chainGrip * slip;
            ch[0].set(0, 0, (float) -chainTorque);
            ch[1].set(0, 0, (float) chainTorque);
            onChassis.set(0, 0, (float) -chainTorque);
        })).name = "chain";
    }

    // ---- the picture ----

    void addPicture(Scene s) {
        // every step: the basket turns with the crank, the gears with the shafts,
        // the selector slides to the selected gear
        s.onStep(e -> {
            basket.setRotation(moto.engine.crank.getAngle(), 0);
            double a = inShaft.getAngle();
            for (int g = 1; g <= 4; g++) {
                in[g].setRotation((float) a, 0);
                out[g].setRotation((float) (-a * rIn[g] / rOut[g]), 0);   // meshed: opposite way
            }
            int g = moto.gearIndex;
            double target = g == 0 ? neutralX() : x[g];
            dogX += (target - dogX) * 0.003;
            dog.setState(dogX, -D / 2, 0, 0);
        }).name = "gearbox picture";

        // the gear changed: the selected pair lights up
        s.onCondition(() -> shown != moto.gearIndex, e -> {
            shown = moto.gearIndex;
            for (int g = 1; g <= 4; g++) {
                in[g].color = g == shown ? GOLD : STEEL;
                out[g].color = g == shown ? GOLD : STEEL;
            }
        }).everyStep = true;
    }
}

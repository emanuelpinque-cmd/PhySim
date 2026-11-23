import IO.SimIO;
import Canvas.PhySimCanvas;
import Process.SimProcess;
import Runner.RealTimeRunner;
import Sim.Axle;
import Sim.Circle;
import Sim.DampingForce;
import Sim.ObjectSim;
import Sim.Polygon;
import Sim.Rgb;
import Sim.Scene;
import Script.OnCondition;
import Audio.EngineVoice;
import Audio.Sound;
import Audio.StarterVoice;

import javax.swing.JFrame;
import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;

// A motorcycle moved by the 4-stroke Engine.
//
// Two scenes run in lockstep by one runner: the engine's (gas, no gravity, elastic
// collisions) and the bike's (gravity, grip). They are joined by a CHAIN with a
// CLUTCH: a torque between the crank and the rear wheel, proportional to how much
// they slip with respect to the gear ratio. The crank pushes the wheel and the
// wheel holds the crank back: the only energy source is the explosions.
//
// The throttle comes in through IO (SimIO.setInput("throttle", 0..1)): the engine's
// injector reads it (more fuel per cycle), and two triggers of the bike move the
// rider's hand (twists the grip) and his body (leans forward).
// The rider and the decorations are pieces without collisions placed by a script
// every step on top of the chassis.
public class Moto {
    // ---- parameters to play with ----
    // gears: crank turns per wheel turn (N, 1, 2, 3, 4). More = more push, less speed
    public static float[] ratios = {0, 1.2f, 0.75f, 0.5f, 0.33f};
    public static float clutchTime = 0.8f;    // s to let the clutch out (it slips meanwhile)
    public static float shiftTime = 0.25f;    // s with the clutch open while changing gear
    public static float frontBrake = 10.0f;   // brake: dry friction torque on the axle (N·m)
    public static float rearBrake = 60.0f;    // (the front one stronger would flip the bike over)
    public static float wheelR = 0.33f;
    public static float bikeMass = 4.0f;      // chassis + rider
    public static float wheelMass = 0.5f;
    public static float flywheel = 0.3f;      // engine flywheel density for the bike (the engine alone uses 1)
    public static float airDrag = 0.4f;       // N per m/s: the air holds the bike back

    public final Engine engine;
    public final Scene scene;                  // the bike's world
    public final SimIO io;                     // the door for the throttle (engine scene)
    public final SimIO controls;               // the door for gear and brakes (bike scene)
    public final Gearbox gearbox;
    public int gearIndex = 0;                  // 0 = N
    public final EngineVoice engineSound = new EngineVoice();
    public final StarterVoice starterSound = new StarterVoice();
    double soundRpm = 0;
    public boolean shifting = false;
    Axle rear, front;
    Polygon brakeLight;
    public Polygon chassis, rearWheel, frontWheel;
    Polygon road;                              // the first piece of road (still): reference for the air
    // how engaged the clutch is (0 open .. 1 closed); the "clutch" trigger moves it
    public double clutch = 0;

    // rider pose: lean of the torso and twist of the hand, and where they're going
    double lean = 0.25, leanTarget = 0.25, twist = 0.3, twistTarget = 0.3;
    double offX, offY;                         // chassis center of mass in the bike frame
    Polygon fork, bar, block, pipe, torso, thigh, shin, upperArm, forearm, hand, visor, chinGuard;
    Circle head;

    // ground height at x: flat start, then gentle hills (at most ~4°)
    static double ground(double x) {
        if (x < 20) return 0;
        double k = Math.min(1, (x - 20) / 30);   // the hills grow slowly
        return k * (0.6 * Math.sin((x - 20) / 25) + 0.3 * Math.sin((x - 20) / 7.3));
    }

    public Moto() {
        Engine.friction = 0.3f;                // the bike is the load now
        Engine.idleFuel = 3;                   // throttle closed: just enough to keep it running
        Engine.flywheelDensity = Moto.flywheel; // a light flywheel: the wheel can slow the engine down
        engine = new Engine();
        io = new SimIO(engine.scene);
        io.setInput("throttle", 0);

        Scene s = new Scene();
        s.setGravity(-9.8f);                   // before adding objects
        s.step = engine.scene.step;            // same clock for both worlds
        s.timeWarp = 1.0f;
        s.collisionK = 5000.0f;
        s.cNormal = 30.0f;
        s.cTangent = 20.0f;                    // the tires' grip
        s.specificHeat = 1.0e6f;              // tires and chassis don't glow
        scene = s;
        controls = new SimIO(s);
        controls.setInput("gear", 0);
        buildRoad(s);
        buildBike(s);
        addScripts(s);
        gearbox = new Gearbox(this);
        addSound(engine.scene);
    }

    // ---- sound: triggers that start, stop and tune voices of PhySim's mixer ----

    // the engine here turns at 50..110 rpm, too slow to be heard as a tone: the sound
    // uses the range of a real small bike (~1400 at idle .. ~6000)
    static double audioRpm(double rpm) { return Math.max(600, Math.min(9500, 1400 * Math.pow(Math.abs(rpm) / 55, 2))); }

    void addSound(Scene es) {
        // running: its sound; stalled: silence
        // (on the rpm averaged over ~0.1 s: at low speed the crank almost stops at every
        // compression for an instant, that's not a stall)
        es.onCondition(() -> Math.abs(soundRpm) > 8, e -> Sound.play(engineSound)).name = "engine sound on";
        es.onCondition(() -> Math.abs(soundRpm) <= 8, e -> Sound.stop(engineSound)).name = "engine sound off";
        // every 20 ms: pitch from the rpm, roughness from the throttle
        es.every(0, 0.02f, e -> {
            soundRpm += (engine.rpm() - soundRpm) * 0.2;
            engineSound.rpm = audioRpm(soundRpm);
            engineSound.load = es.input("throttle", 0);
            starterSound.voltage = Math.min(1, engine.battery / 30);
        }).name = "engine sound tune";
        // starter: its whine while it cranks
        es.onCondition(() -> engine.starterOn && engine.battery > 0.5, e -> Sound.play(starterSound)).name = "starter sound on";
        es.onCondition(() -> !engine.starterOn || engine.battery <= 0.5, e -> Sound.stop(starterSound)).name = "starter sound off";
        // empty battery: the starter relay only clicks
        es.onCondition(() -> engine.starterOn && engine.battery <= 0.5, e -> Sound.click()).name = "dead battery click";
    }

    void buildRoad(Scene s) {
        for (double x = -30; x < 600; x += 2) {
            double y0 = ground(x), y1 = ground(x + 2);
            Polygon q = new Polygon(new float[]{(float) x, (float) (x + 2), (float) (x + 2), (float) x},
                    new float[]{(float) y0, (float) y1, (float) (y1 - 3), (float) (y0 - 3)});
            q.setFixed(true);
            q.color = Rgb.of(70, 96, 60);
            s.addObject(q);
            if (road == null) road = q;
        }
        for (double wx : new double[]{-32, 602}) {
            Polygon wall = Polygon.rectangle((float) wx, 4, 4, 14, 0);
            wall.setFixed(true);
            wall.color = Rgb.of(90, 96, 112);
            s.addObject(wall);
        }
    }

    void buildBike(Scene s) {
        // bike frame: x forward, y up, origin on the ground under the bike
        chassis = new Polygon(new float[]{-0.95f, 0.45f, 0.7f, 0.35f, -0.55f, -1.0f},
                new float[]{0.62f, 0.55f, 0.95f, 1.12f, 1.05f, 0.9f});
        chassis.setDensity(bikeMass / chassis.getMass());
        chassis.color = Rgb.of(200, 50, 45);
        rearWheel = Polygon.regular(-0.7f, wheelR + 0.01f, wheelR, 24, 0);
        frontWheel = Polygon.regular(0.72f, wheelR + 0.01f, wheelR, 24, 0);
        for (Polygon w : new Polygon[]{rearWheel, frontWheel}) {
            w.setDensity(wheelMass / w.getMass());
            w.color = Rgb.of(35, 35, 40);
            w.showRotation = true;
        }
        s.addObject(chassis);
        s.addObject(rearWheel);
        s.addObject(frontWheel);
        offX = chassis.getX();
        offY = chassis.getY();
        // air drag on the chassis (relative to the ground, which doesn't move)
        chassis.addForce(new DampingForce(road, airDrag, 1e9f, 1e9f, 0.0f));
        rear = s.addAxle(new Axle(chassis, rearWheel, -0.7, wheelR + 0.01));
        front = s.addAxle(new Axle(chassis, frontWheel, 0.72, wheelR + 0.01));
        rear.rotDamping = 0.01f;
        front.rotDamping = 0.01f;
        rear.frictionSpeed = 2.0f;     // smooth enough for a strong brake on a light wheel
        front.frictionSpeed = 2.0f;
        rear.visible = false;          // the canvas would draw a big hub over the wheel
        front.visible = false;

        // decorations and rider: no collisions, placed by the script every step
        int metal = Rgb.of(150, 155, 165);
        fork = piece(s, 0.8f, 0.07f, metal);
        bar = piece(s, 0.28f, 0.06f, Rgb.of(60, 60, 65));
        block = piece(s, 0.5f, 0.38f, Rgb.of(95, 100, 112));
        pipe = piece(s, 0.95f, 0.08f, Rgb.of(170, 170, 175));
        brakeLight = piece(s, 0.1f, 0.12f, Rgb.of(90, 20, 20));
        int jacket = Rgb.of(40, 70, 150), pants = Rgb.of(45, 45, 55), skin = Rgb.of(230, 190, 150);
        thigh = piece(s, 0.5f, 0.17f, pants);
        shin = piece(s, 0.46f, 0.14f, pants);
        torso = piece(s, 0.6f, 0.26f, jacket);
        upperArm = piece(s, 0.4f, 0.11f, jacket);
        forearm = piece(s, 0.4f, 0.1f, jacket);
        hand = piece(s, 0.13f, 0.09f, skin);
        head = new Circle(0.14f, 0, 0);
        head.color = Rgb.of(240, 200, 40);     // helmet
        head.setFixed(true);
        s.addObject(head);
        head.setCollidable(false);
        // safety first: the helmet has a dark visor and a chin guard
        visor = piece(s, 0.11f, 0.09f, Rgb.of(30, 40, 60));
        chinGuard = piece(s, 0.1f, 0.06f, Rgb.of(225, 185, 35));
        pose();
    }

    static Polygon piece(Scene s, float w, float h, int c) {
        Polygon p = Polygon.rectangle(0, 0, w, h, 0);
        p.setFixed(true);
        p.color = c;
        s.addObject(p);
        p.setCollidable(false);
        return p;
    }

    // ---- the scripts ----

    void addScripts(Scene s) {
        // gearbox: the "gear" input asks for a gear (0 = N .. 4). The shift: open the
        // clutch, a moment later put the new gear in and close the clutch again (it
        // slips while it closes). In N the clutch stays open: the engine turns free
        OnCondition shift = s.onCondition(() -> !shifting && requestedGear() != gearIndex, e -> {
            shifting = true;
            e.scene.after(shiftTime, e2 -> {
                gearIndex = requestedGear();
                shifting = false;
            });
        });
        shift.everyStep = true;
        shift.name = "shift";

        // brakes (inputs "frontBrake", "rearBrake"): dry friction on the wheel's axle,
        // it holds the wheel against the chassis at any speed; the brake light turns on
        s.onCondition(() -> scene.input("frontBrake", 0) > 0.5f, e -> front.rotFriction = frontBrake).name = "front brake";
        s.onCondition(() -> scene.input("frontBrake", 0) <= 0.5f, e -> front.rotFriction = 0).name = "front brake off";
        s.onCondition(() -> scene.input("rearBrake", 0) > 0.5f, e -> rear.rotFriction = rearBrake).name = "rear brake";
        s.onCondition(() -> scene.input("rearBrake", 0) <= 0.5f, e -> rear.rotFriction = 0).name = "rear brake off";
        s.onCondition(this::braking, e -> brakeLight.color = Rgb.of(255, 40, 30)).name = "brake light on";
        s.onCondition(() -> !braking(), e -> brakeLight.color = Rgb.of(90, 20, 20)).name = "brake light off";

        // clutch lever (input "clutch", 1 = pulled) and gear shifts open the clutch at
        // once; letting go, it closes in clutchTime (it slips meanwhile). Braking
        // doesn't touch it: with a gear in, the wheel holds the engine back
        s.onStep(e -> {
            boolean open = scene.input("clutch", 0) > 0.5f || shifting;
            if (open) clutch = 0;
            else clutch = Math.min(1, clutch + scene.step / clutchTime);
        }).name = "clutch lever";

        // the rider's hand and body follow the throttle (an IO input of the engine)
        s.onCondition(() -> engine.scene.input("throttle", 0) > 0.5f, e -> {
            twistTarget = -0.8;     // twists the grip
            leanTarget = 0.6;       // and leans forward
        }).name = "throttle open";
        s.onCondition(() -> engine.scene.input("throttle", 0) <= 0.5f, e -> {
            twistTarget = 0.3;
            leanTarget = 0.25;
        }).name = "throttle closed";

        // every step: the rider and the decorations go where the chassis is
        s.onStep(e -> {
            lean += (leanTarget - lean) * 0.002;    // smooth, ~0.5 s
            twist += (twistTarget - twist) * 0.004;
            pose();
        }).name = "rider";
    }

    public int requestedGear() { return Math.max(0, Math.min(4, Math.round(scene.input("gear", 0)))); }

    public boolean braking() { return scene.input("frontBrake", 0) > 0.5f || scene.input("rearBrake", 0) > 0.5f; }

    // one runner for the three worlds (engine, bike, gearbox), same clock; the
    // gearbox's triggers join them (clutch, gear, chain)
    public RealTimeRunner runner() {
        return new RealTimeRunner(scene) {
            @Override
            public void step() {
                for (SimProcess t : engine.scene.tasks) t.run();
                engine.scene.time += engine.scene.step;
                super.step();
                for (SimProcess t : gearbox.scene.tasks) t.run();
                gearbox.scene.time += gearbox.scene.step;
            }
        };
    }

    // ---- placing the pieces (bike frame -> world) ----

    void place(ObjectSim o, double bx, double by, double angle) {
        double a = chassis.getAngle(), c = Math.cos(a), sn = Math.sin(a);
        double lx = bx - offX, ly = by - offY;
        o.setState(chassis.getX() + lx * c - ly * sn, chassis.getY() + lx * sn + ly * c,
                chassis.getVX(), chassis.getVY());
        if (o instanceof Polygon p) p.setRotation((float) (a + angle), 0);
    }

    // a limb between two points of the bike frame
    void limb(Polygon p, double x1, double y1, double x2, double y2) {
        place(p, (x1 + x2) / 2, (y1 + y2) / 2, Math.atan2(y2 - y1, x2 - x1));
    }

    void pose() {
        // bike
        limb(fork, 0.72, wheelR, 0.52, 1.12);
        place(bar, 0.5, 1.17, -0.4);
        place(block, 0.0, 0.5, 0);
        limb(pipe, -0.15, 0.4, -1.05, 0.62);
        place(brakeLight, -1.0, 0.98, 0);
        // rider: hip on the seat, knee forward, foot on the peg
        double hx = -0.35, hy = 1.12, kx = 0.12, ky = 0.98, fx = -0.08, fy = 0.52;
        limb(thigh, hx, hy, kx, ky);
        limb(shin, kx, ky, fx, fy);
        double sx = hx + 0.55 * Math.sin(lean), sy = hy + 0.55 * Math.cos(lean);   // shoulder
        limb(torso, hx, hy, sx, sy);
        double hx2 = sx + 0.2 * Math.sin(lean + 0.15), hy2 = sy + 0.2 * Math.cos(lean + 0.15);
        place(head, hx2, hy2, 0);
        place(visor, hx2 + 0.09, hy2 + 0.01, -lean * 0.5);
        place(chinGuard, hx2 + 0.08, hy2 - 0.08, -lean * 0.5);
        // arm: shoulder -> elbow -> grip, two segments of 0.4 (elbow below the line)
        double gx = 0.55, gy = 1.16, dx = gx - sx, dy = gy - sy, d = Math.min(Math.hypot(dx, dy), 0.79);
        double along = d / 2, up = Math.sqrt(Math.max(0, 0.16 - along * along));
        double ex = sx + dx / Math.hypot(dx, dy) * along + dy / Math.hypot(dx, dy) * up;
        double ey = sy + dy / Math.hypot(dx, dy) * along - dx / Math.hypot(dx, dy) * up;
        limb(upperArm, sx, sy, ex, ey);
        limb(forearm, ex, ey, gx, gy);
        place(hand, gx + 0.03, gy, twist);      // the hand on the grip, twisted by the throttle
    }

    // ---- window ----

    public static void main(String[] args) {
        Moto m = new Moto();
        RealTimeRunner runner = m.runner();
        PhySimCanvas bike = new PhySimCanvas(m.scene, 0);
        bike.scale = 110.0f;
        bike.trail = 255;
        bike.background = new Color(18, 22, 36);
        bike.follow = m.chassis;
        PhySimCanvas eng = new PhySimCanvas(m.engine.scene, 0);
        eng.scale = 9.0f;
        eng.trail = 255;
        eng.follow = new Circle(1, 0, 11.5f);
        PhySimCanvas box = new PhySimCanvas(m.gearbox.scene, 0);
        box.scale = 17.0f;
        box.trail = 255;
        box.follow = new Circle(1, -0.9f, 0);

        JFrame f = new JFrame("PhySim · moto");
        f.setSize(1200, 800);
        f.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        JPanel panel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0;
                if (bike.frame != null) g.drawImage(bike.frame, 0, 0, null);
                int x = getWidth() - 312;
                if (eng.frame != null) {
                    g.drawImage(eng.frame, x, 12, null);
                    g.setColor(new Color(120, 125, 140));
                    g.drawRect(x, 12, eng.frame.getWidth(), eng.frame.getHeight());
                }
                if (box.frame != null) {
                    g.drawImage(box.frame, x, 364, null);
                    g.setColor(new Color(120, 125, 140));
                    g.drawRect(x, 364, box.frame.getWidth(), box.frame.getHeight());
                    m.drawGears(g, x + 12, 364 + 24);
                }
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.setColor(new Color(225, 228, 240));
                g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
                g.drawString(m.hud(), 14, 26);
                g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
                g.setColor(new Color(160, 165, 185));
                g.drawString("acelerar W/↑/espacio · embrague C/shift · cambios E sube, Q baja, 0-4 (0 = N) · freno del. S/↓ · tras. A/← · arranque R", 14, 48);
            }
        };
        panel.setFocusable(true);
        panel.addKeyListener(new KeyAdapter() {
            int gear = 0;      // the gear asked for (the bike changes when it can)

            void keys(KeyEvent e, float v) {
                switch (e.getKeyCode()) {
                    case KeyEvent.VK_UP, KeyEvent.VK_W, KeyEvent.VK_SPACE -> m.io.setInput("throttle", v);
                    case KeyEvent.VK_DOWN, KeyEvent.VK_S -> m.controls.setInput("frontBrake", v);
                    case KeyEvent.VK_LEFT, KeyEvent.VK_A -> m.controls.setInput("rearBrake", v);
                    case KeyEvent.VK_C, KeyEvent.VK_SHIFT -> m.controls.setInput("clutch", v);
                    case KeyEvent.VK_R -> m.io.setInput("starter", v);
                    default -> {
                        if (v == 0) return;
                        int k = e.getKeyCode();
                        if (k == KeyEvent.VK_E) gear = Math.min(4, gear + 1);
                        else if (k == KeyEvent.VK_Q) gear = Math.max(0, gear - 1);
                        else if (k >= KeyEvent.VK_0 && k <= KeyEvent.VK_4) gear = k - KeyEvent.VK_0;
                        else if (k == KeyEvent.VK_N) gear = 0;
                        else return;
                        m.controls.setInput("gear", gear);
                    }
                }
            }

            @Override
            public void keyPressed(KeyEvent e) { keys(e, 1); }

            @Override
            public void keyReleased(KeyEvent e) { keys(e, 0); }
        });
        panel.addMouseWheelListener(e -> bike.scale *= (float) Math.pow(1.1, -e.getPreciseWheelRotation()));
        f.add(panel);
        f.setVisible(true);
        panel.requestFocusInWindow();

        new Thread(runner).start();
        while (true) {
            if (panel.getWidth() > 0) {
                bike.renderFrame(panel.getWidth(), panel.getHeight());
                eng.renderFrame(300, 340);
                box.renderFrame(300, 200);
            }
            panel.repaint();
            try {
                Thread.sleep(16);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    public String hud() {
        double rpm = engine.crank.getOmega() * 60 / (2 * Math.PI);
        return String.format("%.0f km/h · motor %s · batería %.0f%%%s · marcha %s%s · embrague %s · acelerador %s%s · %.0f m",
                chassis.getVX() * 3.6, Math.abs(rpm) < 8 ? "CALADO (R)" : String.format("%.0f rpm", rpm),
                engine.battery, engine.starterOn ? " (arranque)" : "",
                gearIndex == 0 ? "N" : String.valueOf(gearIndex), shifting ? " (cambiando)" : "",
                clutch < 0.05 ? "suelto" : clutch < 0.99 ? "patinando" : "puesto",
                engine.scene.input("throttle", 0) > 0.5f ? "ABIERTO" : "cerrado", braking() ? " · FRENANDO" : "",
                chassis.getX());
    }

    // "N 1 2 3 4" with the gear in, over the gearbox inset
    public void drawGears(Graphics2D g, int x, int y) {
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 18));
        String[] names = {"N", "1", "2", "3", "4"};
        for (int i = 0; i < 5; i++) {
            boolean on = i == gearIndex;
            g.setColor(on ? new Color(225, 180, 60) : new Color(110, 115, 130));
            g.drawString(names[i], x + i * 26, y);
        }
    }
}

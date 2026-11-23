package Game;

import IO.BodyState;
import IO.Snapshot;

import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.Timer;
import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Random;

// A small 2D KSP-like game on top of PhySim.
//
// Responsibilities:
//   PhySim (Sim/Process/Runner)  physics: gravity, collisions, atmosphere drag,
//                                heat from energy conservation, integration
//   IO (SimIO)                   the door: commands in, snapshots out
//   Game (this package)          controls, rules (fuel, warp limits, crashes,
//                                burning up), drawing
//
// The game never touches the engine: it reads io.snapshot() and changes things
// only through io.* commands.
public class SpaceGame extends JPanel {
    static final float[] WARPS = {1, 2, 4, 10, 50, 100, 1000, 10000, 100000};
    static final double CRASH_SPEED = 12;            // m/s against the ground

    final SolarSystem sys = new SolarSystem();
    final HashSet<Integer> keys = new HashSet<>();
    Snapshot snap;

    // rocket controls and game state
    float throttle = 0, fuel = 1;
    boolean sas = true, mapView = false;
    String destroyed = null;                         // null, "CRASHED" or "BURNED UP"
    int warpIndex = 0, focusIndex = -1;              // -1 = map follows the rocket's dominant body
    double flightScale = 3, mapScale = 0;
    double lastTime = -1, lastRelSpeed = 0;
    String status = "";
    // the rocket's recent positions relative to its body (for the reentry trail)
    final ArrayDeque<double[]> trail = new ArrayDeque<>();

    final Font hudFont = new Font(Font.MONOSPACED, Font.PLAIN, 13);
    final Font bigFont = new Font(Font.SANS_SERIF, Font.BOLD, 28);
    final float[][] stars = new float[350][3];

    public SpaceGame() {
        setBackground(Color.BLACK);
        setFocusable(true);
        Random rnd = new Random(3);
        for (float[] s : stars) {
            s[0] = rnd.nextFloat();
            s[1] = rnd.nextFloat();
            s[2] = 0.3f + 0.7f * rnd.nextFloat();
        }
        addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                keys.add(e.getKeyCode());
                onKey(e.getKeyCode());
            }

            @Override
            public void keyReleased(KeyEvent e) { keys.remove(e.getKeyCode()); }
        });
        addMouseWheelListener(e -> {
            double f = Math.pow(1.15, -e.getPreciseWheelRotation());
            if (mapView) mapScale *= f;
            else flightScale = Math.max(1e-6, Math.min(40, flightScale * f));
        });
    }

    public static void main(String[] args) {
        JFrame f = new JFrame("PhySim · Space");
        SpaceGame game = new SpaceGame();
        f.add(game);
        f.setSize(1400, 900);
        f.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        f.setVisible(true);
        game.requestFocusInWindow();
        new Timer(16, e -> {
            game.update();
            game.repaint();
        }).start();
    }

    // ---- Input ----

    void onKey(int k) {
        switch (k) {
            case KeyEvent.VK_M -> {
                mapView = !mapView;
                mapScale = 0;                        // fit the map again
            }
            case KeyEvent.VK_T -> sas = !sas;
            case KeyEvent.VK_Z -> throttle = 1;
            case KeyEvent.VK_X -> throttle = 0;
            case KeyEvent.VK_PERIOD -> setWarp(warpIndex + 1);
            case KeyEvent.VK_COMMA -> setWarp(warpIndex - 1);
            case KeyEvent.VK_TAB -> {
                focusIndex = focusIndex + 1 >= sys.bodies.size() ? -1 : focusIndex + 1;
                mapScale = 0;
            }
            case KeyEvent.VK_R -> {
                if (snap != null) sys.respawn(snap);
                destroyed = null;
                fuel = 1;
                throttle = 0;
                trail.clear();
                setWarp(0);
            }
            default -> { }
        }
    }

    void setWarp(int i) {
        warpIndex = Math.max(0, Math.min(WARPS.length - 1, Math.min(i, maxWarpIndex())));
        sys.io.setTimeWarp(WARPS[warpIndex]);
    }

    // KSP-like rules: only "physics warp" (up to 4x) while burning or inside an atmosphere
    int maxWarpIndex() {
        if (snap == null) return 0;
        Flight f = flight();
        if (throttle > 0 && fuel > 0 && destroyed == null) return 2;
        if (f.body.hasAtmosphere() && f.altitude < f.body.atmoHeight() && !f.landed) return 2;
        return WARPS.length - 1;
    }

    // Integration step for the current warp: bigger steps at high warp, but never
    // more than 1% of the local orbital time scale, and small near the ground
    // (the ground contact is a stiff spring).
    float stepFor(Flight f) {
        double warp = WARPS[warpIndex];
        if (f.landed || f.altitude < 10000) return 0.01f;
        double r = f.altitude + f.body.radius();
        double orbital = Math.sqrt(r * r * r / (SolarSystem.G * f.body.mass()));
        return (float) Math.max(0.01, Math.min(warp / 1e5, Math.min(5.0, 0.01 * orbital)));
    }

    // ---- Update: read the snapshot, apply the rules, send commands ----

    void update() {
        snap = sys.io.snapshot();
        if (snap == null || snap.get(sys.rocket) == null) return;
        double dtSim = lastTime < 0 ? 0 : snap.time() - lastTime;
        lastTime = snap.time();
        BodyState r = snap.get(sys.rocket);
        Flight f = flight();

        // throttle (W/S or Shift/Ctrl)
        float dt = 0.016f;
        if (keys.contains(KeyEvent.VK_W) || keys.contains(KeyEvent.VK_SHIFT)) throttle = Math.min(1, throttle + dt);
        if (keys.contains(KeyEvent.VK_S) || keys.contains(KeyEvent.VK_CONTROL)) throttle = Math.max(0, throttle - dt);

        // game over: too fast against the ground, or too hot
        double rel = Math.hypot(f.relVx, f.relVy);
        if (destroyed == null && f.groundAltitude < 1.0 && lastRelSpeed > CRASH_SPEED) destroyed = "CRASHED";
        if (destroyed == null && r.temperature() > SolarSystem.MAX_TEMPERATURE) destroyed = "BURNED UP";
        lastRelSpeed = rel;

        // fuel
        boolean burning = throttle > 0 && fuel > 0 && destroyed == null && WARPS[warpIndex] <= 4;
        if (burning) fuel = (float) Math.max(0, fuel - throttle * dtSim / SolarSystem.BURN_TIME);

        // thruster = LinearForce along the rocket's axis (+y of the rectangle)
        float thrust = burning ? throttle * SolarSystem.MAX_THRUST : 0;
        float fx = (float) (-Math.sin(r.angle()) * thrust), fy = (float) (Math.cos(r.angle()) * thrust);
        float torque = 0;
        if (destroyed == null && WARPS[warpIndex] <= 4) {
            if (keys.contains(KeyEvent.VK_A)) torque += SolarSystem.MAX_TORQUE;
            if (keys.contains(KeyEvent.VK_D)) torque -= SolarSystem.MAX_TORQUE;
            if (torque == 0 && sas) {
                torque = (float) Math.max(-SolarSystem.MAX_TORQUE, Math.min(SolarSystem.MAX_TORQUE, -r.omega() * 300));
            }
        }
        sys.io.setThruster(sys.thruster, fx, fy, torque);

        // warp rules and the step that goes with the warp
        if (warpIndex > maxWarpIndex()) setWarp(maxWarpIndex());
        sys.io.setStep(stepFor(f));

        // trail: recent positions relative to the body (it moves with the planet)
        BodyState c = f.center;
        trail.addFirst(new double[]{r.x() - c.x(), r.y() - c.y(), r.temperature()});
        while (trail.size() > 90) trail.removeLast();

        double safePe = f.body.radius() + (f.body.hasAtmosphere() ? f.body.atmoHeight() : 0);
        status = destroyed != null ? destroyed : f.landed ? "LANDED"
                : f.body.hasAtmosphere() && f.altitude < f.body.atmoHeight() ? "ATMOSPHERE"
                : f.orbit.bound() && f.orbit.periapsis() > safePe ? "ORBIT" : "FLYING";
    }

    // everything about the rocket relative to the body that rules it
    class Flight {
        Body body;
        BodyState rocket, center;
        double altitude, groundAltitude, relVx, relVy, vertical, horizontal;
        boolean landed;
        Orbit orbit;
    }

    Flight flight() {
        Flight f = new Flight();
        f.rocket = snap.get(sys.rocket);
        f.body = sys.dominant(snap, f.rocket.x(), f.rocket.y());
        f.center = snap.get(f.body.handle());
        double dx = f.rocket.x() - f.center.x(), dy = f.rocket.y() - f.center.y();
        double d = Math.hypot(dx, dy);
        f.altitude = d - f.body.radius();
        f.groundAltitude = f.altitude - SolarSystem.ROCKET_H / 2;
        f.relVx = f.rocket.vx() - f.center.vx();
        f.relVy = f.rocket.vy() - f.center.vy();
        f.vertical = (f.relVx * dx + f.relVy * dy) / d;
        f.horizontal = (f.relVy * dx - f.relVx * dy) / d;
        f.landed = f.groundAltitude < 1.0 && Math.hypot(f.relVx, f.relVy) < 1.0;
        f.orbit = sys.orbit(snap, f.rocket, f.body);
        return f;
    }

    // ---- Drawing ----

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        if (snap == null || snap.get(sys.rocket) == null) {
            g.setColor(Color.WHITE);
            g.drawString("starting PhySim...", 20, 30);
            return;
        }
        Flight f = flight();
        if (mapView) drawMap(g, f);
        else drawFlight(g, f);
        drawHud(g, f);
    }

    // world -> screen
    double camX, camY, scale;

    double sx(double x) { return getWidth() / 2.0 + (x - camX) * scale; }

    double sy(double y) { return getHeight() / 2.0 - (y - camY) * scale; }

    void drawFlight(Graphics2D g, Flight f) {
        camX = f.rocket.x();
        camY = f.rocket.y();
        scale = flightScale;

        // sky: space, or the planet's sky color inside its atmosphere
        float air = f.body.airDensity(f.altitude);
        Color space = new Color(4, 5, 12);
        g.setColor(f.body.sky() == null ? space : mix(space, f.body.sky(), air * 0.85f));
        g.fillRect(0, 0, getWidth(), getHeight());
        drawStars(g, 1 - air);

        for (Body b : sys.bodies) drawBody(g, b, 0);
        drawTrail(g, f);
        drawRocket(g, f);
    }

    void drawMap(Graphics2D g, Flight f) {
        Body focus = focusIndex < 0 ? f.body : sys.bodies.get(focusIndex);
        BodyState c = snap.get(focus.handle());
        camX = c.x();
        camY = c.y();
        if (mapScale == 0) mapScale = 0.42 * Math.min(getWidth(), getHeight()) / viewRadius(focus);
        scale = mapScale;
        g.setColor(new Color(4, 5, 12));
        g.fillRect(0, 0, getWidth(), getHeight());
        drawStars(g, 0.6f);

        // planet orbits and spheres of influence
        g.setStroke(new BasicStroke(1.2f));
        for (Body b : sys.bodies) {
            if (b.parent() == null) continue;
            BodyState st = snap.get(b.handle()), par = snap.get(b.parent().handle());
            Orbit o = sys.orbit(snap, st, b.parent());
            g.setColor(withAlpha(b.color(), 110));
            g.draw(toScreen(o.path(par.x(), par.y(), Double.MAX_VALUE, 720)));
            double soi = sys.soi(snap, b) * scale;
            g.setColor(new Color(255, 255, 255, 25));
            g.draw(new Ellipse2D.Double(sx(st.x()) - soi, sy(st.y()) - soi, 2 * soi, 2 * soi));
        }
        for (Body b : sys.bodies) drawBody(g, b, 4);

        // the rocket's orbit around the body that rules it, with Ap / Pe
        BodyState center = f.center;
        g.setStroke(new BasicStroke(2f));
        g.setColor(new Color(90, 255, 140));
        g.draw(toScreen(f.orbit.path(center.x(), center.y(), sys.soi(snap, f.body), 1440)));
        g.setFont(hudFont);
        double[] pe = f.orbit.point(center.x(), center.y(), 0);
        mark(g, pe, "Pe " + dist(f.orbit.periapsis() - f.body.radius()), new Color(120, 200, 255));
        if (f.orbit.bound() && f.orbit.apoapsis() < sys.soi(snap, f.body)) {
            double[] ap = f.orbit.point(center.x(), center.y(), Math.PI);
            mark(g, ap, "Ap " + dist(f.orbit.apoapsis() - f.body.radius()), new Color(255, 180, 90));
        }
        double rx = sx(f.rocket.x()), ry = sy(f.rocket.y());
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Double(rx - 4, ry - 4, 8, 8));
        g.drawString("rocket", (int) rx + 7, (int) ry - 6);
        g.setColor(new Color(200, 200, 210));
        g.drawString("MAP · focus: " + focus.name() + (focusIndex < 0 ? " (auto)" : "") + "   Tab: change focus   wheel: zoom",
                getWidth() / 2 - 200, 24);
    }

    // how much of the world the map shows around a body
    double viewRadius(Body b) {
        double r = b.radius() * 4;
        for (Body c : sys.bodies) {
            if (c.parent() != b) continue;
            BodyState a = snap.get(c.handle()), p = snap.get(b.handle());
            r = Math.max(r, Math.hypot(a.x() - p.x(), a.y() - p.y()) * 1.15);
        }
        return r;
    }

    void drawBody(Graphics2D g, Body b, double minPx) {
        BodyState st = snap.get(b.handle());
        double x = sx(st.x()), y = sy(st.y());
        double r = Math.max(minPx, b.radius() * scale);
        double reach = r + b.atmoHeight() * scale;
        if (x + reach < 0 || y + reach < 0 || x - reach > getWidth() || y - reach > getHeight()) return;

        if (r > 20000) {
            // too big to draw as a circle: only the arc of the surface near the screen
            if (b.hasAtmosphere()) {
                g.setColor(withAlpha(b.sky(), 70));
                g.fill(arc(x, y, reach));
            }
            g.setColor(b.color());
            g.fill(arc(x, y, r));
            g.setColor(b.color().darker());
            g.setStroke(new BasicStroke(2f));
            g.draw(arc(x, y, r));
            return;
        }
        // atmosphere: a glow that fades with altitude
        if (b.hasAtmosphere() && b.atmoHeight() * scale > 2) {
            float in = (float) (r / reach);
            g.setPaint(new RadialGradientPaint(new Point.Double(x, y), (float) reach,
                    new float[]{0, in, Math.min(0.999f, in + (1 - in) * 0.3f), 1},
                    new Color[]{withAlpha(b.sky(), 160), withAlpha(b.sky(), 160), withAlpha(b.sky(), 60), withAlpha(b.sky(), 0)}));
            g.fill(new Ellipse2D.Double(x - reach, y - reach, 2 * reach, 2 * reach));
        }
        // the body, lit from the Sun
        BodyState sun = snap.get(sys.sun.handle());
        double lx = sun.x() - st.x(), ly = sun.y() - st.y(), ll = Math.hypot(lx, ly);
        if (b == sys.sun || ll == 0) {
            g.setPaint(new RadialGradientPaint(new Point.Double(x, y), (float) (r * 1.6),
                    new float[]{0, 0.6f, 1}, new Color[]{new Color(255, 250, 220), b.color(), withAlpha(b.color(), 0)}));
            g.fill(new Ellipse2D.Double(x - r * 1.6, y - r * 1.6, r * 3.2, r * 3.2));
        } else {
            Point.Double lit = new Point.Double(x + lx / ll * r * 0.5, y - ly / ll * r * 0.5);
            g.setPaint(new RadialGradientPaint(lit, (float) (r * 1.6), new float[]{0, 1},
                    new Color[]{b.color().brighter(), b.color().darker().darker()}));
            g.fill(new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r));
        }
        if (mapView || r < 40) {
            g.setColor(new Color(220, 220, 230));
            g.setFont(hudFont);
            g.drawString(b.name(), (int) (x + r + 5), (int) (y - r * 0.3));
        }
    }

    // the part of a huge circle (center x, y, radius r in pixels) that faces the
    // screen, closed through the center: a thin wedge Java2D can fill
    Path2D.Double arc(double x, double y, double r) {
        double cx = getWidth() / 2.0 - x, cy = getHeight() / 2.0 - y;
        double mid = Math.atan2(cy, cx);
        double span = Math.min(Math.PI, 3.0 * Math.hypot(getWidth(), getHeight()) / r);
        Path2D.Double p = new Path2D.Double();
        int n = 96;
        for (int i = 0; i <= n; i++) {
            double a = mid - span + 2 * span * i / n;
            double px = x + r * Math.cos(a), py = y + r * Math.sin(a);
            if (i == 0) p.moveTo(px, py);
            else p.lineTo(px, py);
        }
        p.lineTo(x, y);
        p.closePath();
        return p;
    }

    // reentry trail: the rocket's recent positions, glowing with its temperature
    void drawTrail(Graphics2D g, Flight f) {
        BodyState c = f.center;
        double[] prev = null;
        int i = 0;
        for (double[] p : trail) {
            float glow = HeatColor.glow(p[2]);
            if (prev != null && glow > 0.02f) {
                float fade = 1 - (float) i / trail.size();
                Color col = HeatColor.color(new Color(255, 140, 60), p[2]);
                g.setColor(withAlpha(col, (int) (200 * fade * glow)));
                g.setStroke(new BasicStroke((float) Math.max(2, SolarSystem.ROCKET_W * Math.max(scale, 1.5) * (0.5 + glow) * fade),
                        BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new java.awt.geom.Line2D.Double(sx(c.x() + prev[0]), sy(c.y() + prev[1]), sx(c.x() + p[0]), sy(c.y() + p[1])));
            }
            prev = p;
            i++;
        }
        g.setStroke(new BasicStroke(1f));
    }

    void drawRocket(Graphics2D g, Flight f) {
        BodyState r = f.rocket;
        double px = sx(r.x()), py = sy(r.y());
        double s = Math.max(scale, 1.5);               // never smaller than ~18 px
        double w = SolarSystem.ROCKET_W * s, h = SolarSystem.ROCKET_H * s;
        float glow = HeatColor.glow(r.temperature());

        // shock layer: a glowing cap on the side that faces the air flow
        if (glow > 0.02f && f.body.airDensity(f.altitude) > 0) {
            double vx = f.relVx, vy = f.relVy, v = Math.hypot(vx, vy);
            if (v > 1) {
                double ox = px + vx / v * h * 0.55, oy = py - vy / v * h * 0.55;
                float rad = (float) (h * (0.6 + glow));
                Color c = HeatColor.color(new Color(255, 150, 60), r.temperature());
                g.setPaint(new RadialGradientPaint(new Point.Double(ox, oy), rad, new float[]{0, 1},
                        new Color[]{withAlpha(c, (int) (220 * glow)), withAlpha(c, 0)}));
                g.fill(new Ellipse2D.Double(ox - rad, oy - rad, 2 * rad, 2 * rad));
            }
        }

        AffineTransform old = g.getTransform();
        g.translate(px, py);
        g.rotate(-r.angle());
        // flame
        if (throttle > 0 && fuel > 0 && destroyed == null && WARPS[warpIndex] <= 4) {
            double len = h * (0.5 + 0.9 * throttle) * (0.85 + 0.3 * Math.random());
            Path2D.Double flame = new Path2D.Double();
            flame.moveTo(-w * 0.4, h / 2);
            flame.lineTo(0, h / 2 + len);
            flame.lineTo(w * 0.4, h / 2);
            flame.closePath();
            g.setPaint(new GradientPaint(0, (float) (h / 2), new Color(255, 250, 200),
                    0, (float) (h / 2 + len), new Color(255, 90, 20, 0)));
            g.fill(flame);
        }
        // fins and nose, body: the 3 x 12 m rectangle PhySim simulates; the
        // body's color comes from its temperature (energy conservation)
        Color hull = HeatColor.color(new Color(235, 238, 245), r.temperature());
        Color red = HeatColor.color(new Color(200, 60, 60), r.temperature());
        g.setColor(red);
        Path2D.Double fins = new Path2D.Double();
        fins.moveTo(-w / 2, h * 0.15);
        fins.lineTo(-w, h / 2);
        fins.lineTo(w, h / 2);
        fins.lineTo(w / 2, h * 0.15);
        fins.closePath();
        g.fill(fins);
        g.setColor(hull);
        g.fill(new Rectangle.Double(-w / 2, -h / 2, w, h));
        g.setColor(new Color(150, 155, 170));
        g.draw(new Rectangle.Double(-w / 2, -h / 2, w, h));
        Path2D.Double nose = new Path2D.Double();
        nose.moveTo(-w / 2, -h / 2);
        nose.lineTo(0, -h / 2 - w * 1.1);
        nose.lineTo(w / 2, -h / 2);
        nose.closePath();
        g.setColor(red);
        g.fill(nose);
        g.setTransform(old);

        if (destroyed != null) {
            g.setColor(new Color(255, 120, 40, 140));
            g.fill(new Ellipse2D.Double(px - 40, py - 40, 80, 80));
        }
    }

    void drawHud(Graphics2D g, Flight f) {
        g.setFont(hudFont);
        int x = 16, y = 28, lh = 18;
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRoundRect(8, 8, 320, 330, 12, 12);
        g.setColor(new Color(220, 225, 235));
        double temp = f.rocket.temperature();
        String[] lines = {
                "Body       " + f.body.name(),
                "Status     " + status,
                "Altitude   " + dist(f.groundAltitude),
                "Vertical   " + String.format("%+.1f m/s", f.vertical),
                "Horizontal " + String.format("%.1f m/s", Math.abs(f.horizontal)),
                "Speed      " + String.format("%.1f m/s", Math.hypot(f.relVx, f.relVy)),
                "Pe         " + dist(f.orbit.periapsis() - f.body.radius()),
                "Ap         " + (f.landed ? "-" : f.orbit.bound() ? dist(f.orbit.apoapsis() - f.body.radius()) : "escape"),
                "Air        " + String.format("%.0f%%", 100 * f.body.airDensity(f.altitude)),
                "SAS        " + (sas ? "ON" : "off"),
                String.format("Warp       x%.0f  (real x%.0f)", WARPS[warpIndex], snap.realWarp()),
                String.format("Time       %s", time(snap.time())),
        };
        for (String l : lines) {
            g.drawString(l, x, y);
            y += lh;
        }
        g.setColor(HeatColor.color(new Color(220, 225, 235), temp));
        g.drawString(String.format("Temp       %.0f K  (max %.0f)", temp, SolarSystem.MAX_TEMPERATURE), x, y);
        y += lh + 6;
        bar(g, x, y, "Throttle", throttle, new Color(255, 170, 60));
        bar(g, x, y + 22, "Fuel", fuel, new Color(90, 200, 255));
        bar(g, x, y + 44, "Heat", (float) Math.min(1, (temp - SolarSystem.AMBIENT) / (SolarSystem.MAX_TEMPERATURE - SolarSystem.AMBIENT)),
                HeatColor.color(new Color(255, 90, 60), temp));

        g.setColor(new Color(200, 200, 210, 200));
        g.drawString("W/S throttle · Z/X full/cut · A/D rotate · T SAS · M map · ,/. warp · Tab focus · R respawn · wheel zoom",
                16, getHeight() - 14);
        if (destroyed != null) {
            g.setFont(bigFont);
            g.setColor(new Color(255, 120, 80));
            g.drawString(destroyed + " — press R", getWidth() / 2 - 160, 70);
        }
    }

    void bar(Graphics2D g, int x, int y, String label, float v, Color c) {
        g.setColor(new Color(220, 225, 235));
        g.drawString(label, x, y + 11);
        g.setColor(new Color(60, 60, 70));
        g.fillRect(x + 90, y, 200, 13);
        g.setColor(c);
        g.fillRect(x + 90, y, (int) (200 * Math.max(0, v)), 13);
    }

    void drawStars(Graphics2D g, float alpha) {
        if (alpha <= 0.02f) return;
        for (float[] s : stars) {
            g.setColor(new Color(1, 1, 1, alpha * s[2]));
            g.fillRect((int) (s[0] * getWidth()), (int) (s[1] * getHeight()), 2, 2);
        }
    }

    void mark(Graphics2D g, double[] p, String text, Color c) {
        double x = sx(p[0]), y = sy(p[1]);
        g.setColor(c);
        g.fill(new Ellipse2D.Double(x - 4, y - 4, 8, 8));
        g.drawString(text, (int) x + 8, (int) y + 4);
    }

    Shape toScreen(Path2D.Double world) {
        AffineTransform t = new AffineTransform(scale, 0, 0, -scale, getWidth() / 2.0 - camX * scale, getHeight() / 2.0 + camY * scale);
        return t.createTransformedShape(world);
    }

    static Color mix(Color a, Color b, float t) {
        t = Math.max(0, Math.min(1, t));
        return new Color((int) (a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }

    static Color withAlpha(Color c, int a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, a)));
    }

    static String dist(double d) {
        if (Double.isInfinite(d)) return "-";
        double a = Math.abs(d);
        if (a >= 1e6) return String.format("%.0f km", d / 1000);
        if (a >= 1e4) return String.format("%.1f km", d / 1000);
        return String.format("%.0f m", d);
    }

    static String time(double t) {
        long s = (long) t;
        return String.format("%dd %02d:%02d:%02d", s / 86400, (s / 3600) % 24, (s / 60) % 60, s % 60);
    }
}

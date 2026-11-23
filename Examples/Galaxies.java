import Runner.GpuRunner;
import Sim.Body;
import Sim.GpuScene;

import java.util.ArrayList;
import java.util.Random;

// Milky Way + Andromeda on the GPU, gravity only (stars don't collide).
//
// Each galaxy has:
//  - a disk of stars (exponential: dense in the center, fading outward), rotating
//  - a bulge (round, dense, old yellowish stars) with mostly random motions
//  - a dark matter halo: invisible and much heavier than the stars. In 2D a halo
//    made of particles is a flat, massive, unstable disk (a real halo is a hot
//    sphere), so it's a rigid potential that moves with its galaxy (GpuScene
//    halos, like Toomre & Toomre 1972): flat rotation curves, the halos pull each
//    other, and dynamical friction brakes them when they overlap, so they merge.
//
// Starting in equilibrium: speeds come from the REAL gravity of the stars,
// measured with one GPU pass (in 2D the pull of an outer ring doesn't cancel),
// plus the halo, and random motions follow the Jeans equation:
//   v_rot^2 = v_circ^2 + sigma^2 * dln(density)/dln(r)
//
// Andromeda is bigger and heavier. They meet on an off-center orbit, both
// spinning the same way as the orbit (prograde): that's what gives long tails.
//
// Use: Galaxies g = new Galaxies(1.0f); runner = new GpuRunner(g.scene, ...);
//      g.startVelocities(runner);
public class Galaxies {
    // disk scale length, disk mass, bulge size, bulge mass, halo speed, halo core, particle counts, colors
    record Galaxy(String name, float rd, float diskMass, float bulgeA, float bulgeMass,
                  float haloV, float haloCore, int nDisk, int nBulge, int diskColor, int bulgeColor) {}

    // random motion (per direction) of each component, as a fraction of the circular speed
    static double SIGMA_DISK = 0.12, SIGMA_BULGE = 0.5;

    public final GpuScene scene;
    final ArrayList<Body> bodies = new ArrayList<>();
    final ArrayList<int[]> kinds = new ArrayList<>();
    final ArrayList<double[]> motion = new ArrayList<>();   // cx, cy, vx, vy, spin sign
    final ArrayList<Galaxy> params = new ArrayList<>();

    // particles: multiply the default counts (1 = ~280k stars)
    public Galaxies(float particles) {
        this(particles, true);
    }

    Galaxies(float particles, boolean both) {
        GpuScene s = new GpuScene();
        s.collisions = false;          // stars don't collide: only gravity
        s.buildTasks();
        s.G = 1.0f;
        s.dt = 4.0f;
        s.theta = 0.5f;
        s.eps2 = 16.0f;                // softening: each particle is a cloud of stars, not a point
        // big domain, coarse cells with room for many stars each
        s.domainHalf = 4096;
        s.cellSize = 8;
        s.slots = 128;
        s.leafSize = 16;
        s.drag = 0;
        s.settleSteps = 0;
        scene = s;

        Galaxy mw = new Galaxy("Milky Way", 100, 1.0f, 30, 0.25f, 0.11f, 150,
                (int) (115000 * particles), (int) (12000 * particles), 0xAFC8FF, 0xFFE0A8);
        Galaxy m31 = new Galaxy("Andromeda", 125, 1.4f, 35, 0.4f, 0.13f, 180,
                (int) (140000 * particles), (int) (15000 * particles), 0xFFE6C8, 0xFFC882);
        if (!both) {
            build(mw, 0, 0, 0, 0, true, 1);
            return;
        }
        // off-center approach: 2400 apart, 900 sideways. First a close pass that
        // throws long tidal tails, they fly apart, fall back and merge over
        // several shorter passes (the halos are never unbound: logarithmic potential)
        double d = 2400, b = 900, v = 0.10;
        double w = 1.4 / 2.4;   // share of the motion each one takes (lighter moves more)
        build(mw, -d * w, -b * w, v * w, 0, true, 1);
        build(m31, d * (1 - w), b * (1 - w), -v * (1 - w), 0, true, 2);
        s.haloFriction = 6e-5f;
        s.frictionRange = 600;
    }

    // positions only: the velocities need the measured gravity (startVelocities)
    void build(Galaxy g, double cx, double cy, double vx0, double vy0, boolean ccw, long seed) {
        GpuScene s = scene;
        Random rnd = new Random(seed);
        int from = s.n;
        int n = g.nDisk + g.nBulge;
        int[] kind = new int[n];
        double mDisk = g.diskMass / Math.max(1, g.nDisk), mBulge = g.bulgeMass / Math.max(1, g.nBulge);
        for (int i = 0; i < n; i++) {
            double r;
            int color;
            float m;
            if (i < g.nDisk) {
                // exponential disk: radius ~ Gamma(2) * rd, cut at 6 rd
                do { r = -g.rd * Math.log(rnd.nextDouble() * rnd.nextDouble()); } while (r > 6 * g.rd);
                kind[i] = 0;
                color = tint(g.diskColor, rnd);
                m = (float) mDisk;
            } else {
                // Plummer-like bulge: M(<r) ~ r^2 / (r^2 + a^2), cut at 5 a
                do { double u = rnd.nextDouble(); r = g.bulgeA * Math.sqrt(u / (1 - u)); } while (r > 5 * g.bulgeA);
                kind[i] = 1;
                color = tint(g.bulgeColor, rnd);
                m = (float) mBulge;
            }
            double ang = rnd.nextDouble() * 2 * Math.PI;
            s.add((float) (cx + r * Math.cos(ang)), (float) (cy + r * Math.sin(ang)), m, 1.0f, color);
        }
        Body body = new Body(from, s.n);
        s.bodies.add(body);
        bodies.add(body);
        kinds.add(kind);
        motion.add(new double[]{cx, cy, vx0, vy0, ccw ? 1 : -1});
        params.add(g);
        // its dark matter halo
        int h = s.halos++;
        s.haloX[h] = cx;
        s.haloY[h] = cy;
        s.haloVX[h] = vx0;
        s.haloVY[h] = vy0;
        s.haloV[h] = g.haloV;
        s.haloCore[h] = g.haloCore;
    }

    // Measure the stars' gravity once on the GPU, add the halo, and give every star
    // the speed that keeps its galaxy in equilibrium; then upload the state.
    public void startVelocities(GpuRunner runner) {
        GpuScene s = scene;
        float[] acc = runner.gravityNow();
        Random rnd = new Random(42);
        for (int gi = 0; gi < bodies.size(); gi++) {
            Body b = bodies.get(gi);
            int[] kind = kinds.get(gi);
            double[] mo = motion.get(gi);
            Galaxy g = params.get(gi);
            // the other galaxy's stars pull the whole galaxy the same way: take that out
            double ax0 = 0, ay0 = 0, mt = 0;
            for (int i = b.from(); i < b.to(); i++) {
                ax0 += acc[2 * i];
                ay0 += acc[2 * i + 1];
                mt += s.mass[i];
            }
            ax0 /= mt;
            ay0 /= mt;
            for (int i = b.from(); i < b.to(); i++) {
                double dx = s.x[i] - mo[0], dy = s.y[i] - mo[1], r = Math.hypot(dx, dy);
                double ux = dx / r, uy = dy / r;
                // inward acceleration: stars (measured; gforce is a force, divide by mass) + own halo
                double ar = -((acc[2 * i] / s.mass[i] - ax0) * ux + (acc[2 * i + 1] / s.mass[i] - ay0) * uy);
                ar += g.haloV * g.haloV * r / (r * r + g.haloCore * g.haloCore);
                double vc2 = Math.max(0, ar * r);
                boolean disk = kind[i - b.from()] == 0;
                double sigma = disk ? SIGMA_DISK : SIGMA_BULGE;
                double slope = disk ? -r / g.rd : -4 * r * r / (r * r + g.bulgeA * g.bulgeA);
                double sig2 = sigma * sigma * vc2;
                double vrot = Math.sqrt(Math.max(0, vc2 + sig2 * slope));   // Jeans: random motion carries part of the weight
                double sd = Math.sqrt(sig2);
                double tx = -uy * mo[4], ty = ux * mo[4];
                s.vx[i] = (float) (mo[2] + tx * vrot + rnd.nextGaussian() * sd);
                s.vy[i] = (float) (mo[3] + ty * vrot + rnd.nextGaussian() * sd);
            }
        }
        runner.uploadState();
    }

    // small random variation of a star color (never 0: 0 means invisible)
    static int tint(int rgb, Random rnd) {
        float f = 0.75f + 0.5f * rnd.nextFloat();
        int r = Math.min(255, (int) (((rgb >> 16) & 255) * f));
        int g = Math.min(255, (int) (((rgb >> 8) & 255) * f));
        int b = Math.min(255, (int) ((rgb & 255) * f));
        return Math.max(1, (r << 16) | (g << 8) | b);
    }
}

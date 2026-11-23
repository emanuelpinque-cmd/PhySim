package Sim;

import Process.*;
import Runner.GpuRunner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Random;

// Like Scene: holds the data and the task list, it doesn't advance by itself.
// The data lives in flat arrays (what the GPU understands) instead of objects.
public class GpuScene {
    public int n = 0;
    public float[] x = new float[1024], y = new float[1024], vx = new float[1024], vy = new float[1024];
    public float[] mass = new float[1024], radius = new float[1024];
    public int[] color = new int[1024];
    public float[] temperature = new float[1024];      // initial temperature of each particle
    public ArrayList<Body> bodies = new ArrayList<>();

    // physics
    public float dt = 0.03f;
    public float G = 0.01f;
    public float theta = 0.4f;      // Barnes-Hut: smaller = more accurate and slower
    public float eps2 = 1.0f;       // gravity softening at short distances
    public float collisionK = 100.0f;
    public float cNormal = 1.0f;
    public float cTangent = 0.4f;
    public float drag = 0.0f;       // global drag (only to settle the planets)
    public boolean gravityOpt = true;
    // false: gravity only (stars don't collide), the collision pass is skipped
    public boolean collisions = true;

    // collision grid and quadtree: they cover [-domainHalf, domainHalf)
    public float domainHalf = 2048.0f;
    public float cellSize = 2.0f;   // = max particle diameter
    public int slots = 8;           // max particles per cell
    public float leafSize = 8.0f;   // quadtree leaf

    // heat from energy conservation: specific heat (per mass), Newton cooling
    // (per unit of surface), ambient temperature
    public float specificHeat = 1.0f;
    public float coolingCoef = 0.01f;
    public float ambientTemperature = 300.0f;
    // heat conducted between two touching particles per unit of temperature difference (Fourier)
    public float conduction = 0.0f;
    // a particle with this many touching neighbors (or more) is buried: it doesn't cool to space
    public float buriedContacts = 5.0f;
    // vaporized rock (above vaporTemperature) pushes its neighbors like a gas:
    // force = thermalPressure * (T - vaporTemperature), conserving energy
    public float thermalPressure = 0.0f;
    public float vaporTemperature = 3000.0f;

    // Up to two rigid dark matter halos (galaxies): logarithmic potential with flat
    // rotation speed haloV and core haloCore, moving with their galaxy. They pull
    // each other the same way they pull stars, and when they overlap (closer than
    // frictionRange) dynamical friction brakes their relative motion: they merge.
    public int halos = 0;
    public double[] haloX = new double[2], haloY = new double[2], haloVX = new double[2], haloVY = new double[2];
    public float[] haloV = new float[2], haloCore = new float[2];
    public float haloFriction = 0.0f, frictionRange = 0.0f;

    // one step of the halos (semi-implicit Euler, like everything else)
    public void advanceHalos(float dt) {
        if (halos < 2) return;
        double dx = haloX[0] - haloX[1], dy = haloY[0] - haloY[1], d2 = dx * dx + dy * dy;
        double d = Math.sqrt(d2);
        // each center falls in the other halo's potential
        double a0 = haloV[1] * haloV[1] / (d2 + haloCore[1] * haloCore[1]);
        double a1 = haloV[0] * haloV[0] / (d2 + haloCore[0] * haloCore[0]);
        double ax0 = -a0 * dx, ay0 = -a0 * dy, ax1 = a1 * dx, ay1 = a1 * dy;
        // dynamical friction while they overlap, stronger the deeper they are
        if (d < frictionRange) {
            double f = haloFriction * (1 - d / frictionRange);
            double rvx = haloVX[0] - haloVX[1], rvy = haloVY[0] - haloVY[1];
            ax0 -= f * rvx; ay0 -= f * rvy;
            ax1 += f * rvx; ay1 += f * rvy;
        }
        haloVX[0] += dt * ax0; haloVY[0] += dt * ay0;
        haloVX[1] += dt * ax1; haloVY[1] += dt * ay1;
        for (int h = 0; h < 2; h++) {
            haloX[h] += dt * haloVX[h];
            haloY[h] += dt * haloVY[h];
        }
    }

    public float time = 0.0f;
    public volatile boolean isRunning = true;

    // settling: the first settleSteps steps with drag, then launcher
    public int settleSteps = 0;
    public boolean launched = false;
    public Runnable launcher;

    public GpuRunner runner;
    public ArrayList<GpuProcess> tasks = new ArrayList<>();

    // what the canvas draws (published by the runner)
    public record Frame(float[] x, float[] y, float[] heat, float time, long steps) {}
    public volatile Frame frame;

    public GpuScene() { buildTasks(); }

    // tasks of one step, in order (each one is a compute shader)
    public void buildTasks() {
        tasks.clear();
        tasks.add(new GpuPrevProcess(this));       // saves the previous state
        tasks.add(new GpuCellProcess(this));       // collision grid
        if (gravityOpt) {
            tasks.add(new GpuTreeProcess(this));   // Barnes-Hut quadtree
            tasks.add(new GpuGravityProcess(this));// gravity with the quadtree
        }
        if (collisions) tasks.add(new GpuCollisionProcess(this));  // collisions with the 3x3 cells
        tasks.add(new GpuForceProcess(this));      // sum, speed, position
    }

    public int gridDim() { return (int) (2 * domainHalf / cellSize); }

    public int leafDim() { return (int) (2 * domainHalf / leafSize); }

    public int levels() { return Integer.numberOfTrailingZeros(leafDim()) + 1; }

    public int add(float px, float py, float m, float r, int rgb) {
        if (n == x.length) {
            int c = n * 2;
            x = Arrays.copyOf(x, c); y = Arrays.copyOf(y, c);
            vx = Arrays.copyOf(vx, c); vy = Arrays.copyOf(vy, c);
            mass = Arrays.copyOf(mass, c); radius = Arrays.copyOf(radius, c);
            color = Arrays.copyOf(color, c);
            temperature = Arrays.copyOf(temperature, c);
        }
        x[n] = px; y[n] = py; vx[n] = 0; vy[n] = 0;
        mass[n] = m; radius[n] = r; color[n] = rgb;
        temperature[n] = ambientTemperature;
        return n++;
    }

    // Disc planet: hexagonal lattice with some disorder and particles of
    // different sizes (0.85 to 1) so it behaves like a fluid and not a crystal.
    // Core up to coreFrac of the radius with density coreDensity.
    public Body addPlanet(float cx, float cy, float R, float coreFrac, float coreDensity,
                          int core, int mantleIn, int mantleOut, long seed) {
        return addPlanet(cx, cy, R, coreFrac, coreDensity, core, mantleIn, mantleOut, seed,
                ambientTemperature, ambientTemperature);
    }

    // Same, with a hot interior: the core starts at coreTemp and the mantle goes
    // from mantleTemp (next to the core) down to the ambient at the surface.
    public Body addPlanet(float cx, float cy, float R, float coreFrac, float coreDensity,
                          int core, int mantleIn, int mantleOut, long seed,
                          float coreTemp, float mantleTemp) {
        Random rnd = new Random(seed);
        int from = n;
        float dx = 2.0f, dy = (float) Math.sqrt(3);
        int rows = (int) (R / dy) + 1;
        for (int j = -rows; j <= rows; j++) {
            float off = (Math.abs(j) % 2) * 1.0f;
            for (float px = -R + off; px <= R; px += dx) {
                float py = j * dy;
                float jx = (rnd.nextFloat() - 0.5f) * 0.2f, jy = (rnd.nextFloat() - 0.5f) * 0.2f;
                float d = (float) Math.sqrt(px * px + py * py) / R;
                if (d > 1.0f) continue;
                float r = 0.85f + 0.15f * rnd.nextFloat();
                float density = d < coreFrac ? coreDensity : 1.0f;
                int c = d < coreFrac ? core : Rgb.mix(mantleIn, mantleOut, (d - coreFrac) / (1 - coreFrac));
                int i = add(cx + px + jx, cy + py + jy, (float) Math.PI * r * r * density, r, c);
                if (d < coreFrac) {
                    temperature[i] = coreTemp;
                } else {
                    float t = (d - coreFrac) / (1 - coreFrac);          // 0 at the core, 1 at the surface
                    temperature[i] = ambientTemperature + (mantleTemp - ambientTemperature) * (1 - t) * (1 - t);
                }
            }
        }
        Body b = new Body(from, n);
        bodies.add(b);
        return b;
    }

    public float massOf(Body b) {
        float m = 0;
        for (int i = b.from(); i < b.to(); i++) m += mass[i];
        return m;
    }

    public float[] centerOf(Body b) {
        double sx = 0, sy = 0, m = 0;
        for (int i = b.from(); i < b.to(); i++) { sx += x[i] * mass[i]; sy += y[i] * mass[i]; m += mass[i]; }
        return new float[]{(float) (sx / m), (float) (sy / m)};
    }

    public void shift(Body b, float dx, float dy) {
        for (int i = b.from(); i < b.to(); i++) { x[i] += dx; y[i] += dy; }
    }

    public void setVelocity(Body b, float vx0, float vy0) {
        for (int i = b.from(); i < b.to(); i++) { vx[i] = vx0; vy[i] = vy0; }
    }

    // rigid spin around (cx, cy)
    public void spin(Body b, float cx, float cy, float omega) {
        for (int i = b.from(); i < b.to(); i++) {
            vx[i] += -omega * (y[i] - cy);
            vy[i] += omega * (x[i] - cx);
        }
    }
}

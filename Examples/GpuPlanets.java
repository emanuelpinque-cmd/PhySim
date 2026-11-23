import Sim.Body;
import Sim.GpuScene;

import Sim.Rgb;

// Proto-Earth + Theia impact. The default run (Main, Render) follows Cuk & Stewart
// (2012): a fast-spinning young Earth (70% of breakup) hit almost head-on (15 deg)
// by a small, fast Theia (15% of Earth's area, 2x escape velocity). The impact
// vaporizes rock, melts much of the mantle and throws it into a disk where a moon
// forms. Same scene as Planets.java but with
// many more particles and somewhat more realistic:
//  - big planets (tens of thousands of particles each)
//  - particles of different sizes: they behave like a fluid, not a crystal
//  - iron core 2.5x denser
//  - they first settle under their own gravity (equilibrium) and only then collide
//  - parameters scaled so the impact stays stable with big planets
public class GpuPlanets {

    // R: Earth radius (in particle radii); theiaFrac: Theia area / Earth area
    // angleDeg: impact angle (0 = head-on); vFactor: speed in multiples of escape velocity
    public static GpuScene tierraTheia(float R, float theiaFrac, float angleDeg, float vFactor) {
        return tierraTheia(R, theiaFrac, angleDeg, vFactor, 0.7f);
    }

    // spin: Earth's spin as a fraction of the speed at which it would fly apart
    // (the young Earth spun fast: days of a few hours), in the same sense as the impact
    public static GpuScene tierraTheia(float R, float theiaFrac, float angleDeg, float vFactor, float spin) {
        GpuScene s = new GpuScene();
        // same relations as the CPU scene, scaled to the size:
        // smaller G so the pressure at the center doesn't crush the particles,
        // higher k and smaller dt so the high-speed impact stays stable
        s.G = 0.01f * (250.0f / R);
        s.dt = 0.03f;
        s.collisionK = 100.0f;
        s.cNormal = 1.0f;
        s.cTangent = 0.4f;
        s.theta = 0.4f;
        // heat: low specific heat so the impact energy shows as glowing rock;
        // conduction spreads it between touching particles, and only the
        // particles exposed to space cool down (Newton)
        s.specificHeat = 0.003f;
        s.coolingCoef = 6.2e-6f;
        s.conduction = 0.002f;
        // vaporized rock pushes like a gas, so the ejecta spreads into a cloud
        s.thermalPressure = 0.01f;
        s.vaporTemperature = 3000.0f;

        float r = R * (float) Math.sqrt(theiaFrac);
        // hot interiors: iron core at 2300 K, mantle from 1400 K down to the ambient at the surface
        Body earth = s.addPlanet(0, 0, R, 0.5f, 2.5f,
                Rgb.of(255, 170, 60), Rgb.of(50, 100, 200), Rgb.of(130, 200, 255), 1, 2300, 1400);
        float contact = R + r;
        float d0 = 1.8f * contact;
        Body theia = s.addPlanet(-d0, 0, r, 0.45f, 2.5f,
                Rgb.of(255, 235, 140), Rgb.of(190, 60, 35), Rgb.of(255, 150, 80), 2, 2200, 1300);

        float mE = s.massOf(earth), mT = s.massOf(theia), M = mE + mT, G = s.G;
        float vEsc = (float) Math.sqrt(2 * G * M / contact);
        float vImp = vFactor * vEsc;
        float v0 = (float) Math.sqrt(Math.max(0.01, vImp * vImp - 2 * G * M * (1 / contact - 1 / d0)));
        // height so the angular momentum matches an impact at angleDeg
        float b = contact * vImp * (float) Math.sin(Math.toRadians(angleDeg)) / v0;
        s.shift(theia, 0, b);

        // settle: global drag during settleSteps steps
        s.drag = 0.01f;
        s.settleSteps = 3000;

        // when settling ends: launch velocities (center of mass at rest)
        s.launcher = () -> {
            float[] cE = s.centerOf(earth), cT = s.centerOf(theia);
            float d = (float) Math.hypot(cT[0] - cE[0], cT[1] - cE[1]);
            float v = (float) Math.sqrt(Math.max(0.01, vImp * vImp - 2 * G * M * (1 / contact - 1 / d)));
            s.setVelocity(theia, v * mE / M, 0);
            s.setVelocity(earth, -v * mT / M, 0);
            // the young Earth spins fast, in the same sense as Theia's orbit around it
            // (Theia comes from the left and above, moving right: clockwise)
            float breakup = (float) Math.sqrt(G * mE / (R * R * R));
            s.spin(earth, cE[0], cE[1], -spin * breakup);
        };
        return s;
    }
}

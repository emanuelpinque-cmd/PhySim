import Canvas.PhySimCanvas;
import Canvas.PhySimGpuCanvas;
import Runner.GpuRunner;
import Runner.MainRunner;
import Runner.ParallelRunner;
import Sim.GpuScene;
import Sim.Scene;

import java.nio.file.Path;

public class Main {
    // 0: small scene, MainRunner (CPU, single thread)
    // 1: demanding collision (7200 objects), ParallelRunner (CPU, all cores)
    // 2: Earth + Theia (~3000 particles), ParallelRunner (CPU)
    // 3: Earth + Theia (~90,000 particles), GpuRunner (GPU, Vulkan)
    // 4: polygons (squares, rectangles, triangles, hexagons...) + circles, MainRunner
    // 5: Space, a small 2D KSP-like game (Game package, through the IO)
    // 6: Milky Way + Andromeda, GpuRunner (stars + dark matter, gravity only)
    // 7: a small car with motorized axles driving over hills, RealTimeRunner
    // 8: a 4-stroke engine driven by triggers (scripts), RealTimeRunner
    // 9: that engine moving a motorcycle; hold UP / W / SPACE to open the throttle (IO)
    static final int SCENE = 9;

    public static void main(String[] args) {
        int scene = args.length > 0 ? Integer.parseInt(args[0]) : SCENE;
        if (scene == 9) {
            Moto.main(args);
            return;
        }
        if (scene == 8) {
            Engine engine = new Engine();
            PhySimCanvas canvas = new PhySimCanvas(engine.scene, 16);
            canvas.scale = 26.0f;
            canvas.trail = 255;            // no trails
            // the camera follows a point that never moves: the middle of the engine
            canvas.follow = new Sim.Circle(1, 0, 11.5f);
            new Thread(canvas).start();
            new Thread(new Runner.RealTimeRunner(engine.scene)).start();
            return;
        }
        if (scene == 7) {
            Car car = new Car();
            PhySimCanvas canvas = new PhySimCanvas(car.scene, 16);
            canvas.scale = 14.0f;
            canvas.trail = 255;            // no trails
            canvas.follow = car.chassis;
            new Thread(canvas).start();
            new Thread(new Runner.RealTimeRunner(car.scene)).start();
            return;
        }
        if (scene == 6) {
            runGalaxies(args.length > 1 ? Float.parseFloat(args[1]) : 1.0f);
            return;
        }
        if (scene == 5) {
            Game.SpaceGame.main(args);
            return;
        }
        if (scene == 3) {
            runGpu(args.length > 1 ? Float.parseFloat(args[1]) : 400.0f);
            return;
        }

        Scene s;
        MainRunner runner;
        if (scene == 1) {
            s = Bench.demandingScene(60);
            runner = new ParallelRunner(s, 0);
        } else if (scene == 4) {
            s = Shapes.demo();
            runner = new MainRunner(s, 1);
        } else if (scene == 2) {
            s = Planets.tierraTheia(45.0f, 0.6f, 25.0f, 1.6f);
            runner = new ParallelRunner(s, 1);
        } else {
            s = new Scene();
            s.setGravity(0.0f);
            s.addSquareOfCircles(10, 2.0f, -50.0f, 5.0f, 0.1f);
            s.addSquareOfCircles(10, 2.0f, 50.0f, -5.05f, -0.1f);
            runner = new MainRunner(s, 1);
        }

        PhySimCanvas canvas = new PhySimCanvas(s, 16);
        if (scene == 2) canvas.scale = 2.0f;
        if (scene == 4) {
            canvas.scale = 6.0f;
            canvas.trail = 140;
        }
        new Thread(canvas).start();
        new Thread(runner).start();
    }

    // particles: 1 = ~300,000 (stars + dark matter), 2 = ~600,000...
    static void runGalaxies(float particles) {
        Galaxies g = new Galaxies(particles);
        GpuScene s = g.scene;
        GpuRunner runner = new GpuRunner(s, Path.of("shaders"));
        g.startVelocities(runner);          // speeds from the measured gravity: galaxies in equilibrium
        System.out.printf("%s: %,d particulas%n", runner.vk.deviceName, s.n);

        PhySimGpuCanvas canvas = new PhySimGpuCanvas(s, 16);
        canvas.scale = 1400.0f / 4200.0f;      // both galaxies in view (wheel: zoom)
        canvas.followRadius = 6000;           // follow the center of mass of everything
        canvas.additive = true;               // stars add their light
        canvas.brightness = 0.25f;            // higher: the faint tidal tails show up, the centers saturate
        canvas.glowTrail = 0.0f;              // no trails: a fresh picture every frame
        canvas.title = "Milky Way + Andromeda · " + runner.vk.deviceName;

        new Thread(canvas).start();
        new Thread(runner).start();
    }

    // radius: Earth radius in particle radii (250 -> ~90,000 particles)
    static void runGpu(float radius) {
        // fast-spinning young Earth hit almost head-on by a small, fast Theia (Cuk & Stewart 2012)
        GpuScene s = GpuPlanets.tierraTheia(radius, 0.1f, 30.0f, 1.0f, 2.0f);
        GpuRunner runner = new GpuRunner(s, Path.of("shaders"));
        System.out.printf("%s: %,d particulas%n", runner.vk.deviceName, s.n);

        PhySimGpuCanvas canvas = new PhySimGpuCanvas(s, 16);
        canvas.scale = 1400.0f / (5.5f * radius);   // ~5.5 radii visible across the window
        canvas.followRadius = 3 * radius;
        canvas.title = runner.vk.deviceName;
        canvas.colorByHeat = true;          // color = temperature only, not the planets' colors

        new Thread(canvas).start();
        new Thread(runner).start();
    }
}

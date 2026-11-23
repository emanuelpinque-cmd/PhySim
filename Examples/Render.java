import Canvas.PhySimCanvas;
import Canvas.PhySimGpuCanvas;
import Runner.GpuRunner;
import Runner.MainRunner;
import Runner.ParallelRunner;
import Sim.GpuScene;
import Sim.Scene;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

// Renders the demo GIFs in demos/ without opening a window (needs ffmpeg).
// Usage: ./run.sh render [name]   (no name = all)
public class Render {
    static final int W = 640, H = 400;
    static String only;

    public static void main(String[] args) throws Exception {
        only = args.length > 0 ? args[0] : "all";
        Files.createDirectories(Path.of("demos"));

        // GPU: Earth + Theia like Cuk & Stewart (2012): fast-spinning Earth, small fast
        // Theia almost head-on; hot cores; colors show temperature only
        gpu("theia_gpu", "GPU  ·  spinning Earth + Theia  ·  color = temperature  ·  15°  ·  2 v_esc",
                GpuPlanets.tierraTheia(400, 0.15f, 15, 2.0f, 0.7f), 400, 2800, 34000, 100, true);
        // GPU: two almost equal planets, ~135k particles, 40 degrees
        gpu("twins_gpu", "GPU  ·  twin planets  ·  40°  ·  1.3 v_esc",
                GpuPlanets.tierraTheia(280, 0.9f, 40, 1.3f), 280, 2800, 25000, 70, false);
        // CPU: same Earth + Theia scene with ParallelRunner, ~3k objects
        Scene theia = Planets.tierraTheia(45.0f, 0.6f, 25.0f, 1.6f);
        cpu("theia_cpu", "CPU  ·  ParallelRunner  ·  Earth + Theia", theia, new ParallelRunner(theia, 0), 2.3f, 4200, 16, 70);
        // CPU: polygons and circles falling into a box with ramps
        Scene shapes = Shapes.demo();
        cpu("shapes_cpu", "CPU  ·  polygons + circles", shapes, new MainRunner(shapes, 0), 3.4f, 5200, 16, 140);
        // CPU: two blocks of 3600 circles each, head-on
        // CPU: 4-stroke engine driven by triggers (scripts)
        engine("engine_cpu", 7.0f);
        // CPU: the engine moving a motorcycle: 1st, throttle, up to 4th, brakes in gear
        // until the engine stalls, neutral, starter
        moto("moto_cpu", 26.0f);
        Scene blocks = Bench.demandingScene(60);
        cpu("blocks_cpu", "CPU  ·  ParallelRunner  ·  7,200 circles", blocks, new ParallelRunner(blocks, 0), 2.0f, 650, 3, 70);
        System.exit(0);
    }

    static boolean skip(String name) { return !only.equals("all") && !only.equals(name); }

    static void gpu(String name, String label, GpuScene s, float R, int from, int to, int every, boolean heatColors) throws Exception {
        if (skip(name)) return;
        Path dir = Files.createTempDirectory("physim_" + name);
        GpuRunner r = new GpuRunner(s, Path.of("shaders"));
        PhySimGpuCanvas c = new PhySimGpuCanvas(s, 0);
        c.scale = W / (5.5f * R);
        c.followRadius = 3 * R;
        c.colorByHeat = heatColors;
        int frame = 0;
        String info = String.format("%,d particles  ·  %s", s.n, r.vk.deviceName.replaceAll(" \\(.*", ""));
        while (r.steps < to) {
            r.stepBatch();
            c.renderFrame(W, H);
            if (r.steps >= from && r.steps % every == 0) save(c.frame, label, info, dir, frame++);
        }
        r.close();
        gif(dir, name, frame);
    }

    static void cpu(String name, String label, Scene s, MainRunner r, float scale, int steps, int every, int trail) throws Exception {
        if (skip(name)) return;
        Path dir = Files.createTempDirectory("physim_" + name);
        PhySimCanvas c = new PhySimCanvas(s, 0);
        c.scale = scale;
        c.trail = trail;
        int frame = 0;
        int threads = r instanceof ParallelRunner ? Runtime.getRuntime().availableProcessors() : 1;
        String info = String.format("%,d objects  ·  %d thread%s", s.objects.size(), threads, threads == 1 ? "" : "s");
        for (int i = 0; i <= steps; i++) {
            if (i % 2 == 0) c.renderFrame(W, H);
            if (i % every == 0) save(c.frame, label, info, dir, frame++);
            r.step();
        }
        if (r instanceof ParallelRunner p) p.shutdown();
        gif(dir, name, frame);
    }

    // fixed camera on the engine; one frame every 10 ms of simulation
    static void engine(String name, float seconds) throws Exception {
        if (skip(name)) return;
        Path dir = Files.createTempDirectory("physim_" + name);
        Engine en = new Engine();
        MainRunner r = new MainRunner(en.scene, 0);
        PhySimCanvas c = new PhySimCanvas(en.scene, 0);
        c.scale = 14.0f;
        c.trail = 255;
        c.follow = new Sim.Circle(1, 0, 12.0f);
        int frame = 0, every = Math.round(0.01f / en.scene.step);
        for (int i = 0; en.scene.time < seconds; i++) {
            if (i % every == 0) {
                c.renderFrame(W, H);
                save(c.frame, "CPU  ·  4-stroke engine made of triggers  ·  " + en.stroke(),
                        String.format("%d objects  ·  %d triggers  ·  %d explosions  ·  %.1f rad/s",
                                en.scene.objects.size(), en.scene.triggers.size(), en.explosions, en.crank.getOmega()), dir, frame++);
            }
            r.step();
        }
        gif(dir, name, frame);
    }

    // the rider's script: 1st, throttle, shifts up, then brakes
    static void moto(String name, float seconds) throws Exception {
        if (skip(name)) return;
        Path dir = Files.createTempDirectory("physim_" + name);
        Audio.Sound rec = Audio.Sound.record();      // the sound of the ride, to a .wav
        Moto m = new Moto();
        MainRunner r = m.runner();
        PhySimCanvas bike = new PhySimCanvas(m.scene, 0);
        bike.scale = 90.0f;
        bike.trail = 255;
        bike.background = new Color(18, 22, 36);
        bike.follow = m.chassis;
        PhySimCanvas eng = new PhySimCanvas(m.engine.scene, 0);
        eng.scale = 5.0f;
        eng.trail = 255;
        eng.follow = new Sim.Circle(1, 0, 11.5f);
        PhySimCanvas box = new PhySimCanvas(m.gearbox.scene, 0);
        box.scale = 9.0f;
        box.trail = 255;
        box.follow = new Sim.Circle(1, -0.9f, 0);
        // time, gear: up to 4th; at 21 s neutral (after the stall)
        float[][] plan = {{2.5f, 1}, {6, 2}, {9, 3}, {12, 4}, {21, 0}};
        int frame = 0, every = Math.round(0.04f / m.scene.step), next = 0;   // 25 fps = real time (the sound too)
        for (int i = 0; m.scene.time < seconds; i++) {
            float t = m.scene.time;
            if (next < plan.length && t >= plan[next][0]) m.controls.setInput("gear", plan[next++][1]);
            m.io.setInput("throttle", t > 3 && t < 15 ? 1 : 0);
            // braking in gear, clutch in: the wheel holds the engine back until it stalls
            boolean brake = t > 15.5f && t < 21.5f;
            m.controls.setInput("frontBrake", brake ? 1 : 0);
            m.controls.setInput("rearBrake", brake ? 1 : 0);
            m.io.setInput("starter", t > 22 && t < 23.5f ? 1 : 0);    // restart with R
            if (i % every == 0) {
                bike.renderFrame(W, H);
                eng.renderFrame(170, 190);
                box.renderFrame(170, 100);
                Graphics2D g = bike.frame.createGraphics();
                g.drawImage(eng.frame, 12, 56, null);
                g.drawImage(box.frame, 12, 252, null);
                g.setColor(new Color(120, 125, 140));
                g.drawRect(12, 56, 170, 190);
                g.drawRect(12, 252, 170, 100);
                m.drawGears(g, 20, 272);
                g.dispose();
                save(bike.frame, "CPU  ·  motorcycle: engine, clutch, 4-speed gearbox, brakes", m.hud(), dir, frame++);
            }
            r.step();
            if (i % 40 == 0) rec.advance(40 * m.scene.step);    // 10 ms of sound
        }
        gif(dir, name, frame);
        rec.saveWav("demos/" + name + ".wav");
        Process p = new ProcessBuilder("ffmpeg", "-y", "-loglevel", "error", "-i", "demos/" + name + ".gif", "-i", "demos/" + name + ".wav",
                "-movflags", "faststart", "-pix_fmt", "yuv420p", "-vf", "scale=trunc(iw/2)*2:trunc(ih/2)*2", "-shortest", "demos/" + name + ".mp4").inheritIO().start();
        p.waitFor();
        System.out.println("demos/" + name + ".wav + .mp4 (with sound)");
    }

    static void save(BufferedImage img, String label, String info, Path dir, int i) throws Exception {
        BufferedImage out = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(img, 0, 0, null);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
        g.setColor(new Color(225, 228, 240));
        g.drawString(label, 14, 24);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        g.setColor(new Color(150, 155, 175));
        g.drawString(info, 14, 42);
        g.dispose();
        ImageIO.write(out, "png", dir.resolve(String.format("f%05d.png", i)).toFile());
    }

    static void gif(Path dir, String name, int frames) throws Exception {
        String out = "demos/" + name + ".gif";
        Process p = new ProcessBuilder("ffmpeg", "-y", "-loglevel", "error", "-framerate", "25",
                "-i", dir + "/f%05d.png", "-vf",
                "split[a][b];[a]palettegen=max_colors=128:stats_mode=diff[p];[b][p]paletteuse=dither=bayer:bayer_scale=3:diff_mode=rectangle",
                out).inheritIO().start();
        p.waitFor();
        for (File f : dir.toFile().listFiles()) f.delete();
        dir.toFile().delete();
        System.out.printf("%s: %d frames, %.1f MB%n", out, frames, new File(out).length() / 1e6);
    }
}

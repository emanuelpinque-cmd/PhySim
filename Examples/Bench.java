import Process.SimProcess;
import Runner.MainRunner;
import Runner.ParallelRunner;
import Sim.Circle;
import Sim.ObjectSim;
import Sim.Scene;

import Sim.Rgb;
import Sim.SceneCheck;

import java.util.concurrent.Executors;

// Compares MainRunner (sequential) against ParallelRunner on two scenes.
public class Bench {
    static final int WARMUP = 30;

    // two big blocks colliding head-on, no gravity (2*n*n objects)
    public static Scene demandingScene(int n) {
        Scene s = new Scene();
        s.setGravity(0.0f);
        float half = n * 2.0f / 2 + 5.0f;
        s.addSquareOfCircles(n, 2.0f, -half, 0.0f, 2.0f);
        s.addSquareOfCircles(n, 2.0f, half, 1.0f, -2.0f);
        // first block blue, second block orange
        for (ObjectSim o : s.objects.values()) {
            ((Circle) o).color = o.getX() < 0 ? Rgb.of(90, 150, 255) : Rgb.of(255, 150, 60);
        }
        return s;
    }

    // two resting blocks that attract each other with Barnes-Hut and collide
    public static Scene gravityScene(int n) {
        Scene s = new Scene();
        s.setGravity(0.0f);
        s.setGravityOpt(true);
        float half = n * 2.0f / 2 + 20.0f;
        s.addSquareOfCircles(n, 2.0f, -half, 0.0f, 0.3f);
        s.addSquareOfCircles(n, 2.0f, half, 3.0f, -0.3f);
        return s;
    }

    interface SceneMaker { Scene make(); }

    static void compare(String title, SceneMaker maker, int steps) {
        int cores = Runtime.getRuntime().availableProcessors();
        Scene seq = maker.make();
        System.out.printf("== %s: %d objects, %d steps, %d threads%n", title, seq.objects.size(), steps, cores);

        double tSeq = measure(new MainRunner(seq, 0), steps);
        System.out.printf("  %-24s %8.2f ms/step%n", "sequential", tSeq);

        Scene p = maker.make();
        ParallelRunner pr = new ParallelRunner(p, 0, Executors.newFixedThreadPool(cores), 0);
        double tPar = measure(pr, steps);
        pr.shutdown();
        System.out.printf("  %-24s %8.2f ms/step  x%.2f  %s%n", "fixed pool", tPar, tSeq / tPar, same(seq, p));

        Scene v = maker.make();
        ParallelRunner vr = new ParallelRunner(v, 0, Executors.newVirtualThreadPerTaskExecutor(), 0);
        double tVir = measure(vr, steps);
        vr.shutdown();
        System.out.printf("  %-24s %8.2f ms/step  x%.2f  %s%n", "virtual threads", tVir, tSeq / tVir, same(seq, v));

        perTask(maker.make(), steps);
        System.out.println();
    }

    static double measure(MainRunner r, int steps) {
        for (int i = 0; i < WARMUP; i++) r.step();
        long t0 = System.nanoTime();
        for (int i = 0; i < steps; i++) r.step();
        return (System.nanoTime() - t0) / 1e6 / steps;
    }

    // time of each task, sequential
    static void perTask(Scene s, int steps) {
        new MainRunner(s, 0);
        long[] t = new long[s.tasks.size()];
        for (int i = 0; i < WARMUP + steps; i++) {
            for (int k = 0; k < t.length; k++) {
                long t0 = System.nanoTime();
                s.tasks.get(k).run();
                if (i >= WARMUP) t[k] += System.nanoTime() - t0;
            }
        }
        System.out.println("  time per task (sequential):");
        for (int k = 0; k < t.length; k++) {
            SimProcess task = s.tasks.get(k);
            String how = !task.parallel ? "SECUENCIAL" : task.groups() != null ? "clusters" : "slicing";
            System.out.printf("    %-18s %7.2f ms/step  %s%n", task.getClass().getSimpleName(), t[k] / 1e6 / steps, how);
        }
    }

    // same result as the sequential version? (detects races)
    static String same(Scene a, Scene b) {
        double d = SceneCheck.maxDiff(a, b);
        return d == 0.0 ? "same result" : "DIFIERE " + d;
    }

    public static void main(String[] args) {
        compare("collision", () -> demandingScene(60), 300);
        compare("collision + Barnes-Hut gravity", () -> gravityScene(40), 100);
    }
}

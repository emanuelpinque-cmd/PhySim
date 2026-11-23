import Runner.GpuRunner;
import Sim.GpuScene;

import java.nio.file.Path;

// ms per step on the GPU for different sizes of the Earth + Theia scene
public class GpuBench {
    public static void main(String[] args) {
        float[] radii = {45, 100, 180, 250, 350, 400};
        for (float R : radii) {
            GpuScene s = GpuPlanets.tierraTheia(R, 0.6f, 25.0f, 1.6f);
            s.settleSteps = 0;
            GpuRunner r = new GpuRunner(s, Path.of("shaders"));
            for (int i = 0; i < 20; i++) r.stepBatch();       // warm up
            long t0 = System.nanoTime();
            int batches = 30;
            for (int i = 0; i < batches; i++) r.stepBatch();
            double ms = (System.nanoTime() - t0) / 1e6 / (batches * r.stepsPerBatch);
            System.out.printf("R=%5.0f  %,8d particulas  %7.2f ms/paso  (%s)%n", R, s.n, ms, r.vk.deviceName);
            r.close();
        }
    }
}

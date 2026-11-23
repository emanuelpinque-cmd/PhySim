package Runner;

import Gpu.GpuBuffer;
import Gpu.Vk;
import Process.GpuCellProcess;
import Process.GpuGravityProcess;
import Process.GpuPrevProcess;
import Process.GpuProcess;
import Process.GpuTreeProcess;
import Sim.GpuScene;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VkCommandBuffer;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.file.Path;
import java.util.HashMap;

import static org.lwjgl.vulkan.VK10.*;

// Like MainRunner: the only one that modifies the scene. Records the tasks of
// stepsPerBatch steps into a command buffer, sends it to the GPU and when done
// downloads positions and heat for the canvas to draw.
public class GpuRunner implements Runnable {
    GpuScene s;
    public Vk vk;
    public GpuBuffer cur, prev, props, heat, gforce, cforce, cellCount, cellSlots, tree;
    GpuBuffer readState, readHeat, upload, readGravity;
    HashMap<String, Long> pipes = new HashMap<>();
    ByteBuffer pc = MemoryUtil.memAlloc(128);
    VkCommandBuffer cmd;
    VkCommandBuffer oneShot;
    boolean needRecord = true;

    public int stepsPerBatch = 10;
    public volatile double msPerStep = 0;
    public volatile long steps = 0;

    public GpuRunner(GpuScene s, Path shaders) {
        this.s = s;
        s.runner = this;
        vk = new Vk(9, 128);
        int n = s.n;
        long cells = (long) s.gridDim() * s.gridDim();
        long nodes = 0;
        for (int l = 0; l < s.levels(); l++) nodes += (long) (s.leafDim() >> l) * (s.leafDim() >> l);

        cur = vk.deviceBuffer(16L * n);
        prev = vk.deviceBuffer(16L * n);
        props = vk.deviceBuffer(16L * n);
        heat = vk.deviceBuffer(4L * n);
        gforce = vk.deviceBuffer(8L * n);
        cforce = vk.deviceBuffer(16L * n);
        cellCount = vk.deviceBuffer(4L * cells);
        cellSlots = vk.deviceBuffer(4L * cells * s.slots);
        tree = vk.deviceBuffer(16L * nodes);
        readState = vk.hostBuffer(16L * n, true);
        readHeat = vk.hostBuffer(4L * n, true);
        upload = vk.hostBuffer(16L * n, false);
        readGravity = vk.hostBuffer(8L * n, true);
        GpuBuffer[] all = {cur, prev, props, heat, gforce, cforce, cellCount, cellSlots, tree};
        for (int i = 0; i < all.length; i++) vk.bind(i, all[i]);

        for (String name : new String[]{"prev", "insert", "leaf", "reduce", "gravity", "collision", "integrate"}) {
            pipes.put(name, vk.pipeline(shaders.resolve(name + ".spv")));
        }
        cmd = vk.commandBuffer();
        oneShot = vk.commandBuffer();

        // mass and radius (they don't change)
        FloatBuffer fb = upload.mapped.asFloatBuffer();
        for (int i = 0; i < n; i++) fb.put(4 * i, s.mass[i]).put(4 * i + 1, s.radius[i]).put(4 * i + 2, 0).put(4 * i + 3, 0);
        vk.begin(oneShot);
        vk.copy(oneShot, upload, props, 16L * n);
        vk.fill(oneShot, heat);
        vk.fill(oneShot, gforce);
        vk.fill(oneShot, cforce);
        vkEndCommandBuffer(oneShot);
        vk.submitAndWait(oneShot);
        uploadState();
    }

    // uploads the scene's positions and velocities (cur and prev) and the
    // initial temperatures (the heat buffer holds T - ambient)
    public void uploadState() {
        FloatBuffer fb = upload.mapped.asFloatBuffer();
        for (int i = 0; i < s.n; i++) fb.put(4 * i, s.x[i]).put(4 * i + 1, s.y[i]).put(4 * i + 2, s.vx[i]).put(4 * i + 3, s.vy[i]);
        vk.begin(oneShot);
        vk.copy(oneShot, upload, cur, 16L * s.n);
        vk.copy(oneShot, upload, prev, 16L * s.n);
        vkEndCommandBuffer(oneShot);
        vk.submitAndWait(oneShot);
        for (int i = 0; i < s.n; i++) fb.put(i, s.temperature[i] - s.ambientTemperature);
        vk.begin(oneShot);
        vk.copy(oneShot, upload, heat, 4L * s.n);
        vkEndCommandBuffer(oneShot);
        vk.submitAndWait(oneShot);
    }

    // The gravity on every particle right now (fx, fy interleaved), from one pass of
    // the same shaders. Used to start galaxies in equilibrium.
    public float[] gravityNow() {
        vk.begin(oneShot);
        GpuProcess[] passes = {new GpuPrevProcess(s), new GpuCellProcess(s),
                new GpuTreeProcess(s), new GpuGravityProcess(s)};
        for (GpuProcess p : passes) {
            p.record(this, oneShot);
            vk.barrier(oneShot);
        }
        vk.copy(oneShot, gforce, readGravity, 8L * s.n);
        vk.barrier(oneShot);
        vkEndCommandBuffer(oneShot);
        vk.submitAndWait(oneShot);
        vk.invalidate(readGravity);
        float[] g = new float[2 * s.n];
        readGravity.mapped.asFloatBuffer().get(0, g);
        return g;
    }

    void writePushConstants(int level) {
        pc.clear();
        pc.putInt(s.n).putFloat(s.dt).putFloat(s.G).putFloat(s.theta);
        pc.putFloat(s.collisionK).putFloat(s.cNormal).putFloat(s.cTangent).putFloat(s.eps2);
        pc.putFloat(s.domainHalf).putFloat(s.cellSize).putInt(s.gridDim()).putInt(s.slots);
        pc.putFloat(s.leafSize).putInt(s.leafDim()).putInt(s.levels()).putInt(level);
        pc.putFloat(s.drag).putFloat(s.specificHeat).putFloat(s.coolingCoef).putFloat(s.ambientTemperature);
        pc.putFloat(s.conduction).putFloat(s.buriedContacts).putFloat(s.thermalPressure)
                .putFloat(s.vaporTemperature - s.ambientTemperature);
        for (int h = 0; h < 2; h++) {
            boolean on = h < s.halos;
            pc.putFloat(on ? (float) s.haloX[h] : 0).putFloat(on ? (float) s.haloY[h] : 0)
                    .putFloat(on ? s.haloV[h] * s.haloV[h] : 0).putFloat(on ? s.haloCore[h] * s.haloCore[h] : 1);
        }
        pc.flip();
    }

    // used by the tasks: one compute shader with "threads" threads
    public void dispatch(VkCommandBuffer c, String shader, int threads, int level) {
        writePushConstants(level);
        vk.dispatch(c, pipes.get(shader), pc, threads);
    }

    // records stepsPerBatch steps: all tasks in order with barriers
    void record() {
        vk.begin(cmd);
        for (int k = 0; k < stepsPerBatch; k++) {
            for (GpuProcess task : s.tasks) {
                task.record(this, cmd);
                vk.barrier(cmd);
            }
            // the halos don't depend on the stars: move them now, so every recorded
            // step sees them where they are at that step
            s.advanceHalos(s.dt);
        }
        vk.copy(cmd, cur, readState, 16L * s.n);
        vk.copy(cmd, heat, readHeat, 4L * s.n);
        vk.barrier(cmd);
        vkEndCommandBuffer(cmd);
        needRecord = false;
    }

    // runs a batch of steps and downloads the result
    public void stepBatch() {
        if (needRecord || s.halos > 0) record();   // halos move: new push constants each batch
        long t0 = System.nanoTime();
        vk.submitAndWait(cmd);
        double ms = (System.nanoTime() - t0) / 1e6 / stepsPerBatch;
        msPerStep = msPerStep == 0 ? ms : msPerStep * 0.9 + ms * 0.1;
        steps += stepsPerBatch;
        s.time += s.dt * stepsPerBatch;
        readBack();

        // end of settling: no drag, launch velocities
        if (!s.launched && steps >= s.settleSteps) {
            s.launched = true;
            s.drag = 0.0f;
            if (s.launcher != null) s.launcher.run();
            uploadState();
            needRecord = true;
        }
    }

    void readBack() {
        vk.invalidate(readState);
        vk.invalidate(readHeat);
        int n = s.n;
        float[] st = new float[4 * n];
        readState.mapped.asFloatBuffer().get(0, st);
        float[] h = new float[n];
        readHeat.mapped.asFloatBuffer().get(0, h);
        for (int i = 0; i < n; i++) {
            s.x[i] = st[4 * i];
            s.y[i] = st[4 * i + 1];
            s.vx[i] = st[4 * i + 2];
            s.vy[i] = st[4 * i + 3];
        }
        s.frame = new GpuScene.Frame(s.x.clone(), s.y.clone(), h, s.time, steps);
    }

    @Override
    public void run() {
        while (s.isRunning) stepBatch();
    }

    public void close() {
        vkDeviceWaitIdle(vk.device);
        vkDestroyDevice(vk.device, null);
        vkDestroyInstance(vk.instance, null);
    }
}

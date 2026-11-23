package Process;

import Runner.GpuRunner;
import Sim.GpuScene;
import org.lwjgl.vulkan.VkCommandBuffer;

// A task of the scene, like SimProcess. Instead of running on the
// CPU, it "records" its compute shader into the command buffer; the runner puts a
// barrier after each task (same as ParallelRunner between tasks).
public abstract class GpuProcess {
    protected GpuScene s;

    public GpuProcess(GpuScene s) { this.s = s; }

    public abstract void record(GpuRunner r, VkCommandBuffer cmd);
}

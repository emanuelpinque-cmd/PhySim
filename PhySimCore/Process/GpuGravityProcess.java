package Process;

import Runner.GpuRunner;
import Sim.GpuScene;
import org.lwjgl.vulkan.VkCommandBuffer;

// Barnes-Hut gravity with the quadtree (shaders/gravity.comp)
public class GpuGravityProcess extends GpuProcess {
    public GpuGravityProcess(GpuScene s) { super(s); }

    @Override
    public void record(GpuRunner r, VkCommandBuffer cmd) {
        r.dispatch(cmd, "gravity", s.n, 0);
    }
}

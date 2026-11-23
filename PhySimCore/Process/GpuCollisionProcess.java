package Process;

import Runner.GpuRunner;
import Sim.GpuScene;
import org.lwjgl.vulkan.VkCommandBuffer;

// collisions against the 3x3 neighbor cells (shaders/collision.comp)
public class GpuCollisionProcess extends GpuProcess {
    public GpuCollisionProcess(GpuScene s) { super(s); }

    @Override
    public void record(GpuRunner r, VkCommandBuffer cmd) {
        r.dispatch(cmd, "collision", s.n, 0);
    }
}

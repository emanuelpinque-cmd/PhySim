package Process;

import Runner.GpuRunner;
import Sim.GpuScene;
import org.lwjgl.vulkan.VkCommandBuffer;

// saves the previous state (shaders/prev.comp)
public class GpuPrevProcess extends GpuProcess {
    public GpuPrevProcess(GpuScene s) { super(s); }

    @Override
    public void record(GpuRunner r, VkCommandBuffer cmd) {
        r.dispatch(cmd, "prev", s.n, 0);
    }
}

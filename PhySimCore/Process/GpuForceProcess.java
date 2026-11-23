package Process;

import Runner.GpuRunner;
import Sim.GpuScene;
import org.lwjgl.vulkan.VkCommandBuffer;

// force sum + speed + position + heat (shaders/integrate.comp)
public class GpuForceProcess extends GpuProcess {
    public GpuForceProcess(GpuScene s) { super(s); }

    @Override
    public void record(GpuRunner r, VkCommandBuffer cmd) {
        r.dispatch(cmd, "integrate", s.n, 0);
    }
}

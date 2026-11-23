package Process;

import Runner.GpuRunner;
import Sim.GpuScene;
import org.lwjgl.vulkan.VkCommandBuffer;

// collision grid: clears the counters and each particle registers in its
// cell (shaders/insert.comp). No sequential part: it is rebuilt every step.
public class GpuCellProcess extends GpuProcess {
    public GpuCellProcess(GpuScene s) { super(s); }

    @Override
    public void record(GpuRunner r, VkCommandBuffer cmd) {
        r.vk.fill(cmd, r.cellCount);
        r.vk.barrier(cmd);
        r.dispatch(cmd, "insert", s.n, 0);
    }
}

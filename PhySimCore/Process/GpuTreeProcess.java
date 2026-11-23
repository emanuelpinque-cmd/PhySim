package Process;

import Runner.GpuRunner;
import Sim.GpuScene;
import org.lwjgl.vulkan.VkCommandBuffer;

// Barnes-Hut quadtree as a pyramid: the leaves sum their cells
// (shaders/leaf.comp) and each level merges 4 nodes of the level below (shaders/reduce.comp)
public class GpuTreeProcess extends GpuProcess {
    public GpuTreeProcess(GpuScene s) { super(s); }

    @Override
    public void record(GpuRunner r, VkCommandBuffer cmd) {
        int leafDim = s.leafDim();
        r.dispatch(cmd, "leaf", leafDim * leafDim, 0);
        for (int l = 1; l < s.levels(); l++) {
            r.vk.barrier(cmd);
            int d = leafDim >> l;
            r.dispatch(cmd, "reduce", d * d, l);
        }
    }
}

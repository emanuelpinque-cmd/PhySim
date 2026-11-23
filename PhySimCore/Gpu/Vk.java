package Gpu;

import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.*;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.system.MemoryUtil.*;
import static org.lwjgl.vulkan.VK10.*;

// The minimum Vulkan for compute: device, buffers, pipelines,
// one descriptor set with all the buffers, and push constants.
public class Vk {
    public VkInstance instance;
    public VkPhysicalDevice phys;
    public VkDevice device;
    public VkQueue queue;
    public int queueFamily;
    public long cmdPool;
    public long descLayout;
    public long descPool;
    public long descSet;
    public long pipeLayout;
    public long fence;
    public String deviceName;
    VkPhysicalDeviceMemoryProperties memProps = VkPhysicalDeviceMemoryProperties.malloc();

    public Vk(int nBindings, int pushConstantSize) {
        try (MemoryStack st = stackPush()) {
            VkApplicationInfo app = VkApplicationInfo.calloc(st).sType$Default()
                    .pApplicationName(st.UTF8("PhySimGPU")).apiVersion(VK_API_VERSION_1_0);
            VkInstanceCreateInfo ici = VkInstanceCreateInfo.calloc(st).sType$Default().pApplicationInfo(app);
            PointerBuffer pp = st.mallocPointer(1);
            check(vkCreateInstance(ici, null, pp), "vkCreateInstance");
            instance = new VkInstance(pp.get(0), ici);

            // GPU: prefer the discrete one
            IntBuffer cnt = st.mallocInt(1);
            vkEnumeratePhysicalDevices(instance, cnt, null);
            PointerBuffer devs = st.mallocPointer(cnt.get(0));
            vkEnumeratePhysicalDevices(instance, cnt, devs);
            for (int i = 0; i < devs.capacity(); i++) {
                VkPhysicalDevice d = new VkPhysicalDevice(devs.get(i), instance);
                VkPhysicalDeviceProperties props = VkPhysicalDeviceProperties.calloc(st);
                vkGetPhysicalDeviceProperties(d, props);
                if (phys == null || props.deviceType() == VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU) {
                    phys = d;
                    deviceName = props.deviceNameString();
                }
            }
            vkGetPhysicalDeviceMemoryProperties(phys, memProps);

            // queue with compute
            vkGetPhysicalDeviceQueueFamilyProperties(phys, cnt, null);
            VkQueueFamilyProperties.Buffer qf = VkQueueFamilyProperties.calloc(cnt.get(0), st);
            vkGetPhysicalDeviceQueueFamilyProperties(phys, cnt, qf);
            queueFamily = -1;
            for (int i = 0; i < qf.capacity(); i++) {
                if ((qf.get(i).queueFlags() & VK_QUEUE_COMPUTE_BIT) != 0) { queueFamily = i; break; }
            }
            VkDeviceQueueCreateInfo.Buffer qci = VkDeviceQueueCreateInfo.calloc(1, st).sType$Default()
                    .queueFamilyIndex(queueFamily).pQueuePriorities(st.floats(1.0f));
            VkDeviceCreateInfo dci = VkDeviceCreateInfo.calloc(st).sType$Default().pQueueCreateInfos(qci);
            check(vkCreateDevice(phys, dci, null, pp), "vkCreateDevice");
            device = new VkDevice(pp.get(0), phys, dci);
            vkGetDeviceQueue(device, queueFamily, 0, pp);
            queue = new VkQueue(pp.get(0), device);

            LongBuffer lp = st.mallocLong(1);
            VkCommandPoolCreateInfo cpi = VkCommandPoolCreateInfo.calloc(st).sType$Default()
                    .flags(VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT).queueFamilyIndex(queueFamily);
            check(vkCreateCommandPool(device, cpi, null, lp), "vkCreateCommandPool");
            cmdPool = lp.get(0);

            // one descriptor set with nBindings storage buffers, shared by all shaders
            VkDescriptorSetLayoutBinding.Buffer bs = VkDescriptorSetLayoutBinding.calloc(nBindings, st);
            for (int i = 0; i < nBindings; i++) {
                bs.get(i).binding(i).descriptorType(VK_DESCRIPTOR_TYPE_STORAGE_BUFFER)
                        .descriptorCount(1).stageFlags(VK_SHADER_STAGE_COMPUTE_BIT);
            }
            VkDescriptorSetLayoutCreateInfo dli = VkDescriptorSetLayoutCreateInfo.calloc(st).sType$Default().pBindings(bs);
            check(vkCreateDescriptorSetLayout(device, dli, null, lp), "descLayout");
            descLayout = lp.get(0);

            VkDescriptorPoolSize.Buffer ps = VkDescriptorPoolSize.calloc(1, st)
                    .type(VK_DESCRIPTOR_TYPE_STORAGE_BUFFER).descriptorCount(nBindings);
            VkDescriptorPoolCreateInfo dpi = VkDescriptorPoolCreateInfo.calloc(st).sType$Default().maxSets(1).pPoolSizes(ps);
            check(vkCreateDescriptorPool(device, dpi, null, lp), "descPool");
            descPool = lp.get(0);

            VkDescriptorSetAllocateInfo dai = VkDescriptorSetAllocateInfo.calloc(st).sType$Default()
                    .descriptorPool(descPool).pSetLayouts(st.longs(descLayout));
            check(vkAllocateDescriptorSets(device, dai, lp), "descSet");
            descSet = lp.get(0);

            VkPushConstantRange.Buffer pcr = VkPushConstantRange.calloc(1, st)
                    .stageFlags(VK_SHADER_STAGE_COMPUTE_BIT).offset(0).size(pushConstantSize);
            VkPipelineLayoutCreateInfo pli = VkPipelineLayoutCreateInfo.calloc(st).sType$Default()
                    .pSetLayouts(st.longs(descLayout)).pPushConstantRanges(pcr);
            check(vkCreatePipelineLayout(device, pli, null, lp), "pipeLayout");
            pipeLayout = lp.get(0);

            VkFenceCreateInfo fci = VkFenceCreateInfo.calloc(st).sType$Default();
            check(vkCreateFence(device, fci, null, lp), "fence");
            fence = lp.get(0);
        }
    }

    static void check(int res, String what) {
        if (res != VK_SUCCESS) throw new RuntimeException(what + " fallo: " + res);
    }

    int memoryType(int typeBits, int flags) {
        for (int i = 0; i < memProps.memoryTypeCount(); i++) {
            if ((typeBits & (1 << i)) != 0 && (memProps.memoryTypes(i).propertyFlags() & flags) == flags) return i;
        }
        return -1;
    }

    // GPU memory (fast for the shaders)
    public GpuBuffer deviceBuffer(long size) {
        return buffer(size, VK_BUFFER_USAGE_STORAGE_BUFFER_BIT | VK_BUFFER_USAGE_TRANSFER_SRC_BIT
                | VK_BUFFER_USAGE_TRANSFER_DST_BIT, VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT, false);
    }

    // memory the CPU can read/write (to upload and download data)
    public GpuBuffer hostBuffer(long size, boolean forReading) {
        return buffer(size, VK_BUFFER_USAGE_TRANSFER_SRC_BIT | VK_BUFFER_USAGE_TRANSFER_DST_BIT,
                VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT, forReading);
    }

    GpuBuffer buffer(long size, int usage, int flags, boolean cached) {
        try (MemoryStack st = stackPush()) {
            GpuBuffer b = new GpuBuffer();
            b.size = size;
            LongBuffer lp = st.mallocLong(1);
            VkBufferCreateInfo bi = VkBufferCreateInfo.calloc(st).sType$Default().size(size).usage(usage)
                    .sharingMode(VK_SHARING_MODE_EXCLUSIVE);
            check(vkCreateBuffer(device, bi, null, lp), "vkCreateBuffer");
            b.buf = lp.get(0);
            VkMemoryRequirements req = VkMemoryRequirements.calloc(st);
            vkGetBufferMemoryRequirements(device, b.buf, req);

            int type = -1;
            boolean host = (flags & VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT) != 0;
            if (host && cached) {
                // for CPU reads, "cached" memory is better
                type = memoryType(req.memoryTypeBits(), flags | VK_MEMORY_PROPERTY_HOST_CACHED_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT);
                if (type < 0) {
                    type = memoryType(req.memoryTypeBits(), flags | VK_MEMORY_PROPERTY_HOST_CACHED_BIT);
                    b.needsInvalidate = type >= 0;
                }
            }
            if (type < 0 && host) type = memoryType(req.memoryTypeBits(), flags | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT);
            if (type < 0) type = memoryType(req.memoryTypeBits(), flags);
            VkMemoryAllocateInfo ai = VkMemoryAllocateInfo.calloc(st).sType$Default()
                    .allocationSize(req.size()).memoryTypeIndex(type);
            check(vkAllocateMemory(device, ai, null, lp), "vkAllocateMemory (" + size / (1 << 20) + " MB)");
            b.mem = lp.get(0);
            vkBindBufferMemory(device, b.buf, b.mem, 0);
            if (host) {
                PointerBuffer pp = st.mallocPointer(1);
                vkMapMemory(device, b.mem, 0, size, 0, pp);
                b.mapped = memByteBuffer(pp.get(0), (int) size);
            }
            return b;
        }
    }

    public void invalidate(GpuBuffer b) {
        if (!b.needsInvalidate) return;
        try (MemoryStack st = stackPush()) {
            VkMappedMemoryRange r = VkMappedMemoryRange.calloc(st).sType$Default().memory(b.mem).offset(0).size(VK_WHOLE_SIZE);
            vkInvalidateMappedMemoryRanges(device, r);
        }
    }

    public void bind(int binding, GpuBuffer b) {
        try (MemoryStack st = stackPush()) {
            VkDescriptorBufferInfo.Buffer bi = VkDescriptorBufferInfo.calloc(1, st).buffer(b.buf).offset(0).range(VK_WHOLE_SIZE);
            VkWriteDescriptorSet.Buffer w = VkWriteDescriptorSet.calloc(1, st).sType$Default().dstSet(descSet)
                    .dstBinding(binding).descriptorType(VK_DESCRIPTOR_TYPE_STORAGE_BUFFER).descriptorCount(1).pBufferInfo(bi);
            vkUpdateDescriptorSets(device, w, null);
        }
    }

    public long pipeline(Path spv) {
        try (MemoryStack st = stackPush()) {
            byte[] code = Files.readAllBytes(spv);
            ByteBuffer cb = memAlloc(code.length).put(code).flip();
            LongBuffer lp = st.mallocLong(1);
            VkShaderModuleCreateInfo smi = VkShaderModuleCreateInfo.calloc(st).sType$Default().pCode(cb);
            check(vkCreateShaderModule(device, smi, null, lp), "shader " + spv);
            long module = lp.get(0);
            memFree(cb);
            VkPipelineShaderStageCreateInfo stage = VkPipelineShaderStageCreateInfo.calloc(st).sType$Default()
                    .stage(VK_SHADER_STAGE_COMPUTE_BIT).module(module).pName(st.UTF8("main"));
            VkComputePipelineCreateInfo.Buffer pci = VkComputePipelineCreateInfo.calloc(1, st).sType$Default()
                    .stage(stage).layout(pipeLayout);
            check(vkCreateComputePipelines(device, VK_NULL_HANDLE, pci, null, lp), "pipeline " + spv);
            vkDestroyShaderModule(device, module, null);
            return lp.get(0);
        } catch (IOException e) {
            throw new RuntimeException("no se encontro " + spv + " (compila los shaders con run.sh)", e);
        }
    }

    public VkCommandBuffer commandBuffer() {
        try (MemoryStack st = stackPush()) {
            VkCommandBufferAllocateInfo ai = VkCommandBufferAllocateInfo.calloc(st).sType$Default()
                    .commandPool(cmdPool).level(VK_COMMAND_BUFFER_LEVEL_PRIMARY).commandBufferCount(1);
            PointerBuffer pp = st.mallocPointer(1);
            check(vkAllocateCommandBuffers(device, ai, pp), "commandBuffer");
            return new VkCommandBuffer(pp.get(0), device);
        }
    }

    public void begin(VkCommandBuffer cmd) {
        try (MemoryStack st = stackPush()) {
            vkResetCommandBuffer(cmd, 0);
            vkBeginCommandBuffer(cmd, VkCommandBufferBeginInfo.calloc(st).sType$Default());
        }
    }

    // submit and wait until it finishes
    public void submitAndWait(VkCommandBuffer cmd) {
        try (MemoryStack st = stackPush()) {
            VkSubmitInfo si = VkSubmitInfo.calloc(st).sType$Default().pCommandBuffers(st.pointers(cmd));
            check(vkQueueSubmit(queue, si, fence), "vkQueueSubmit");
            vkWaitForFences(device, fence, true, Long.MAX_VALUE);
            vkResetFences(device, fence);
        }
    }

    // barrier: what comes next sees everything written before
    public void barrier(VkCommandBuffer cmd) {
        try (MemoryStack st = stackPush()) {
            VkMemoryBarrier.Buffer mb = VkMemoryBarrier.calloc(1, st).sType$Default()
                    .srcAccessMask(VK_ACCESS_SHADER_WRITE_BIT | VK_ACCESS_TRANSFER_WRITE_BIT)
                    .dstAccessMask(VK_ACCESS_SHADER_READ_BIT | VK_ACCESS_SHADER_WRITE_BIT
                            | VK_ACCESS_TRANSFER_READ_BIT | VK_ACCESS_TRANSFER_WRITE_BIT | VK_ACCESS_HOST_READ_BIT);
            int stages = VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT | VK_PIPELINE_STAGE_TRANSFER_BIT;
            vkCmdPipelineBarrier(cmd, stages, stages | VK_PIPELINE_STAGE_HOST_BIT, 0, mb, null, null);
        }
    }

    public void dispatch(VkCommandBuffer cmd, long pipeline, ByteBuffer pushConstants, int threads) {
        try (MemoryStack st = stackPush()) {
            vkCmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_COMPUTE, pipeline);
            vkCmdBindDescriptorSets(cmd, VK_PIPELINE_BIND_POINT_COMPUTE, pipeLayout, 0, st.longs(descSet), null);
            vkCmdPushConstants(cmd, pipeLayout, VK_SHADER_STAGE_COMPUTE_BIT, 0, pushConstants);
            vkCmdDispatch(cmd, (threads + 255) / 256, 1, 1);
        }
    }

    public void fill(VkCommandBuffer cmd, GpuBuffer b) {
        vkCmdFillBuffer(cmd, b.buf, 0, VK_WHOLE_SIZE, 0);
    }

    public void copy(VkCommandBuffer cmd, GpuBuffer from, GpuBuffer to, long size) {
        try (MemoryStack st = stackPush()) {
            VkBufferCopy.Buffer region = VkBufferCopy.calloc(1, st).srcOffset(0).dstOffset(0).size(size);
            vkCmdCopyBuffer(cmd, from.buf, to.buf, region);
        }
    }
}

package Gpu;

import java.nio.ByteBuffer;

// A Vulkan buffer. "mapped" != null if the CPU can read/write it.
public class GpuBuffer {
    public long buf;
    public long mem;
    public long size;
    public ByteBuffer mapped;
    public boolean needsInvalidate;
}

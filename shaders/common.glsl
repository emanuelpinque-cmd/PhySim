// Shared by all shaders: one thread per particle (or per cell/node).
// Same rule as the CPU version: each thread writes ONLY its own data and reads the
// previous state (prev) of the others.
layout(local_size_x = 256) in;

layout(push_constant) uniform PC {
    uint n; float dt; float G; float theta;
    float k; float cN; float cT; float eps2;
    float domainHalf; float cellSize; uint gridDim; uint slots;
    float leafSize; uint leafDim; uint levels; uint level;
    float drag; float specificHeat; float coolingCoef; float ambient;
    float conduction; float buriedContacts; float thermalPressure; float vaporExcess;
    vec4 halo0; vec4 halo1;   // dark matter halos: center x, y, v^2, core^2 (v^2 = 0: none)
} pc;

layout(std430, binding = 0) buffer Cur    { vec4 cur[];   };  // x, y, vx, vy (current step)
layout(std430, binding = 1) buffer Prev   { vec4 prev[];  };  // x, y, vx, vy (previous step)
layout(std430, binding = 2) buffer Props  { vec4 props[]; };  // mass, radius
layout(std430, binding = 3) buffer Heat   { float heat[]; };   // temperature above ambient
layout(std430, binding = 4) buffer GForce { vec2 gforce[]; }; // gravity (Barnes-Hut)
layout(std430, binding = 5) buffer CForce { vec4 cforce[]; }; // collisions: force xy, heat power z, contacts w
layout(std430, binding = 6) buffer CellCount { uint cellCount[]; };
layout(std430, binding = 7) buffer CellSlots { uint cellSlots[]; };
layout(std430, binding = 8) buffer Tree   { vec4 tree[]; };   // quadtree: mass, CoMx, CoMy, count

ivec2 cellOf(vec2 p) { return ivec2(floor((p + pc.domainHalf) / pc.cellSize)); }

bool inGrid(ivec2 c) {
    return c.x >= 0 && c.y >= 0 && c.x < int(pc.gridDim) && c.y < int(pc.gridDim);
}

uint levelDim(uint l) { return pc.leafDim >> l; }

uint levelOffset(uint l) {
    uint off = 0u, d = pc.leafDim;
    for (uint j = 0u; j < l; j++) { off += d * d; d >>= 1; }
    return off;
}

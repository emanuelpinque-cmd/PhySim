<p align="center">
  <img src="demos/theia_gpu.gif" alt="Moon-forming impact on a fast-spinning young Earth, 166,808 particles on the GPU" width="640">
</p>

<h1 align="center">PhySim</h1>

<p align="center">
  <b>A 2D particle physics engine in Java — from one thread to every CPU core to the GPU, with the same scene logic.</b><br>
  Circles and polygons · spring–damper collisions · Barnes-Hut gravity · spatial grid · Vulkan compute shaders
</p>

<p align="center">
  <img alt="Java" src="https://img.shields.io/badge/Java-17%2B-orange">
  <img alt="Vulkan" src="https://img.shields.io/badge/GPU-Vulkan%20compute-red">
  <img alt="Particles" src="https://img.shields.io/badge/particles-180k%20%40%205%20ms%2Fstep-blue">
</p>

---

PhySim is a rework of the original **PhysicsSimulator** (branch `float-migration-feature`)
and its reorganized copy **PhySimCore**. The physics is the same — circles that collide
through springs with damping, gravity between bodies approximated with a quadtree
(Barnes-Hut) and a sparse grid to find contacts — but the program is rebuilt around
one idea:

> **The `Scene` only holds data and a list of tasks. A `Runner` owns the scene and is the
> only thing that changes it, by running those tasks.**

Because a step is just an ordered list of tasks, the *same* scene can be advanced by a
single thread (`MainRunner`), by every CPU core (`ParallelRunner`), or by the GPU
(`GpuRunner`) — and the multi-threaded result is **bit-for-bit identical** to the
single-threaded one.

## Contents

- [Gallery](#gallery)
- [Quick start](#quick-start)
- [How it works](#how-it-works)
  - [Scene, Runner, Process](#scene-runner-process)
  - [One step, task by task](#one-step-task-by-task)
  - [The rule that makes it parallel](#the-rule-that-makes-it-parallel)
  - [Collisions](#collisions)
  - [Gravity (Barnes-Hut)](#gravity-barnes-hut)
  - [Integration](#integration)
  - [Heat from energy conservation](#heat-from-energy-conservation)
  - [Polygons](#polygons)
  - [Axles](#axles)
  - [Triggers (scripts)](#triggers-scripts)
  - [The motorcycle](#the-motorcycle)
  - [Sound (Audio)](#sound-audio)
- [Runners](#runners)
- [GPU (Vulkan)](#gpu-vulkan)
- [IO and the Space game](#io-and-the-space-game)
- [The Earth + Theia scene](#the-earth--theia-scene)
- [Performance](#performance)
- [Extending](#extending)
- [Project structure](#project-structure)
- [Known limitations](#known-limitations)

## Gallery

Every animation is computed by the engine itself, headless (`./run.sh render`).
Colors mark the layers of each body; particles glow red → orange → white with their
**temperature**, which comes from energy conservation (see [Heat](#heat-from-energy-conservation)).

| | |
|:-:|:-:|
| ![Earth + Theia on the GPU](demos/theia_gpu.gif) | ![Twin planets on the GPU](demos/twins_gpu.gif) |
| **Moon-forming impact, GPU** — 166,808 particles, **color = temperature only** (cold rock is dark gray, then red, orange, yellow, white). Like Ćuk & Stewart (2012): a **fast-spinning young Earth** (70% of breakup) with a hot iron core is hit almost head-on (15°) by a small, fast Theia (15% of Earth's area, 2× escape velocity). The impact vaporizes rock (white jet, ~6000 K), Theia merges, ~40% of the mantle ends above 1100 K, the spin throws molten mantle into arms, and **a moon gathers in orbit**. | **Twin planets, GPU** — 135,083 particles. Two near-equal differentiated planets at 40° and 1.3× escape velocity. |
| ![Earth + Theia on the CPU](demos/theia_cpu.gif) | ![Two blocks on the CPU](demos/blocks_cpu.gif) |
| **Earth + Theia, CPU** — the same scene with ~3,000 circles on `ParallelRunner`. | **Two blocks, CPU** — 7,200 circles colliding head-on, the benchmark scene. |
| ![Polygons and circles](demos/shapes_cpu.gif) | ![4-stroke engine](demos/engine_cpu.gif) |
| **Polygons, CPU** — squares, rectangles, triangles, pentagons and hexagons fall into a box with ramps together with a pile of circles; they tumble, slide and settle flat. | **4-stroke engine, CPU** — crank, rod and piston joined by axles; everything else is triggers: a cam moves the valves, fuel comes in, the spark plug's flame lights it, the flame front spreads, the hot gas pushes the piston and leaves through the exhaust. |
| ![Motorcycle](demos/moto_cpu.gif) | |
| **Motorcycle, CPU** — the engine (top inset) moves the bike through a clutch, a 4-speed gearbox (bottom inset) and a chain, all joined by triggers. Scripted ride: 1st, throttle, up to 4th, then braking in gear until the wheel stalls the engine; neutral, starter. | |

## Quick start

**Requirements**

| | For |
|---|---|
| JDK 17+ (tested with OpenJDK 27) | everything (`record`, pattern matching in `instanceof`) |
| A Vulkan GPU + driver and `glslc` (shaderc) | scene 3 and `gpubench` |
| `ffmpeg` | `./run.sh render` (GIFs) |

LWJGL 3.3.6 (`lwjgl`, `lwjgl-vulkan`, natives for Linux) is bundled in `lib/`.
`run.sh` uses the JDK in `$JDK` (default `~/.jdks/openjdk-27`), compiles the shaders and
the Java sources, and runs:

```bash
./run.sh            # scene 5: Space, a small 2D KSP-like game (also ./run.sh game)
./run.sh 3          # Moon-forming impact on the GPU: spinning Earth, hot cores, color = temperature (~167,000 particles)
./run.sh 3 300      # same, Earth radius 300 (fewer particles, faster)
./run.sh 2          # Earth + Theia on the CPU (ParallelRunner, ~3,000 circles)
./run.sh 1          # two blocks of circles, CPU (ParallelRunner, 7,200 circles)
./run.sh 4          # polygons + circles in a box with ramps, MainRunner
./run.sh 7          # a small car with motorized axles driving over hills
./run.sh 8          # a 4-stroke engine driven by triggers (scripts)
./run.sh 9          # that engine moving a motorcycle: throttle W, clutch C, gears E/Q/0-4, brakes S/A, starter R
./run.sh 6          # Milky Way + Andromeda on the GPU (~282,000 stars)
./run.sh 6 0.6      # same with 60% of the stars (faster)
./run.sh 0          # the original small scene, MainRunner (one thread)
./run.sh bench      # CPU benchmark: MainRunner vs ParallelRunner
./run.sh gpubench   # GPU benchmark for several sizes
./run.sh render     # re-render the GIFs in demos/
```

In the window the mouse wheel zooms; the camera follows the main body.
In VS Code, *Run* (Code Runner) calls `run.sh`.

## How it works

### Modules: the engine apart from the picture

```
PhySimCore/     the physics engine (kernel): Sim, Process, Runner, Script, IO, Gpu
                no java.awt, no Swing, no sound: it only computes
PhySimCanvas/   the default graphics engine (Java/Swing): Canvas/PhySimCanvas, PhySimGpuCanvas
PhySimAudio/    sound (another output): Audio/Sound, voices
Examples/       scenes and programs that use them: Main, Engine, Moto, Car, Planets, Game...
```

Each module compiles with only the ones above it (Core alone; Canvas with Core; Audio
alone). The engine and its outputs only meet through public state:

- **Color is just data**: `int` 0xAARRGGBB (`Rgb.of(r, g, b)`, `Rgb.mix`). PhySim never
  reads it; each graphics engine decides how to use it (PhySimCanvas tints it by
  temperature). Same for `visible`, `showRotation`, the shape (`localVertices()`,
  `getRadius()`), `getAngle()`, `temperature`.
- **A graphics engine is a `CanvasRunner`** (`Runner/CanvasRunner`, in Core): it runs on
  its own thread, **in parallel** with the simulation runner, and only reads. To make
  another one: extend it, implement `open()` (window, context) and `frame()` (read the
  scene, draw), and `start()` it. Nothing in the engine changes.
- **From another process or language** (a web canvas, online): through IO
  (`SimIO`: commands in, `Snapshot` out). Serializing the snapshot to a socket is all
  it takes; the engine doesn't change.

The separation changed no numbers: six scenes (car, shapes, planets, engine,
motorcycle, GPU planet build) give exactly the same results, to 9 decimals, as before.

```java
Scene s = Shapes.demo();
new PhySimCanvas(s, 16).start();              // graphics engine: own thread, reads only
new Thread(new RealTimeRunner(s)).start();    // simulation: own thread
```

### Scene, Runner, Process

```mermaid
flowchart LR
    subgraph Scene["Scene (data only)"]
        O["objects · grid · quadtree"]
        T["tasks: Prev → CellInfo → Cell → Tree → Gravity → Collision → Force → Speed → Position"]
    end
    M["MainRunner<br/>one thread"] -->|runs tasks| T
    P["ParallelRunner<br/>executor"] -->|runs tasks| T
    G["GpuRunner<br/>Vulkan"] -->|runs tasks| GT["GpuScene tasks<br/>(compute shaders)"]
    C["CanvasRunner (PhySimCanvas…)<br/>own thread"] -.->|reads only| O
```

| Piece | Role |
|---|---|
| `Sim/Scene` | Objects, grid, quadtree, parameters and **`tasks`**, the ordered list of what one step does. It never advances by itself. |
| `Runner/MainRunner` | The scene's owner (`scene.mainRunner`). `step()` walks `tasks` in order on its own thread. Same loop as the old `SceneRunner`: step, sleep `delay`, repeat. |
| `Process/SimProcess` | One task. `update(o)` does the work for a single object; `run()` does it for all of them. |
| `Runner/CanvasRunner` | The contract of a graphics engine: its own thread, in parallel, **reads only**. PhySim never draws. The default one is `Canvas/PhySimCanvas` (module PhySimCanvas). |

### One step, task by task

`Scene.buildTasks()` defines the step. Each task maps to the methods of the original
`ObjectSim`:

| # | Task | Does | Distributed as |
|---|---|---|---|
| 1 | `PrevProcess` | `savePrev()`: copies position and speed to `prevX`, `prevY`, `prevSpeedX`, `prevSpeedY` | slicing |
| 2 | `CellInfoProcess` | `updateCellInfo()`: the new cell of each object | slicing |
| 3 | `CellProcess` | moves in the grid **only** the objects that changed cell, marks those cells *dirty*, builds clusters | sequential (~0.2 ms) |
| 4 | `TreeProcess` | builds the Barnes-Hut quadtree (`Square`) | sequential, only with `gravityOpt` |
| 5 | `GravityProcess` | `updateGForces()`: walks the quadtree, fills `VirtualGravityForce`s | slicing, only with `gravityOpt` |
| 6 | `CollisionProcess` | `updateCollisions()`: rebuilds neighbors if needed, updates `CcColisionForce`s | **one cluster of cells per thread** |
| 7 | `ForceProcess` | `updateForces()`: other forces + `updateSum()` (force, torque and heat received) | slicing |
| 8 | `HeatProcess` | `updateTemperature(step)`: heat received − Newton cooling | slicing |
| 9 | `SpeedProcess` | `updateSpeed(step)` | slicing |
| 10 | `PositionProcess` | `updatePosition(step)` | slicing |
| 11 | `TriggerProcess` | checks the triggers and runs their scripts (see [Triggers](#triggers-scripts)) | sequential |

Tasks 4–5 are there only with `gravityOpt` (Barnes-Hut). With `directGravity` they
disappear and every object gets a `GravityForce` (exact N² gravity), computed inside
`ForceProcess`. Positions and speeds are `double` on the CPU (a `float` loses meters at
planetary distances); forces stay `float`.

### The rule that makes it parallel

> **During a step, a method may write only to its own object, and may read only the
> *previous* state (`prev*`) of other objects.**

That single rule removes every data race:

- Collision and gravity forces read `prevX`, `prevY`, `prevSpeedX`, `prevSpeedY` of the
  neighbor, never its live position, so it doesn't matter whether another thread
  already moved it.
- The original `updateCCcolision` added a force to the *neighbor* as well
  (`c.addForce(...)`), which made the collision step impossible to split. Now each object
  builds only **its own** `CcColisionForce`s; the neighbor builds its own. The physics is
  the same (each object still feels every neighbor), but nothing is shared.
- What genuinely touches shared memory (moving objects between cells, building the
  quadtree) is its own **sequential** task and is cheap.

Between two tasks the runner waits for all threads to finish (a barrier), so the order
of the phases is exactly the single-threaded order. That's why `ParallelRunner`
reproduces `MainRunner` bit for bit — `Bench` checks it on every run.

### Collisions

- **Grid** (`Grid`, `Cell`, `Cord`): sparse `HashMap<Cord, Cell>` with cells of size 4.
  Empty cells are garbage-collected.
- **Dirty cells**: when an object changes cell, its old and new cells are marked dirty.
  An object rebuilds its neighbor list (the 3×3 cells around it) **only** if one of those
  cells is dirty, and reuses the `CcColisionForce` of neighbors it already had.
- **Force** (`CcColisionForce`, unchanged): spring `k · penetration` along the normal,
  plus normal and tangential damping (`cNormal`, `cTangent`) from the relative speed.
- **Clusters**: `CollisionProcess.groups()` returns the objects grouped by blocks of
  2×2 cells. Each block goes to one thread, so a thread works on objects that are close
  in space and memory. (2×2 was the fastest of 2, 4 and 8: the dense center of a planet
  splits into more, smaller jobs.)

### Gravity

Two options in `Scene`:

| | Use it for | Cost |
|---|---|---|
| `setDirectGravity(true)` → `GravityForce` | a few bodies (a solar system): exact | N² |
| `setGravityOpt(true)` → Barnes-Hut | many particles (planets made of particles, galaxies) | N log N |

`GravityForce` is the plain sum of `G m₁ m₂ / r²` over every other object, read from
the previous state, so it runs in parallel like any other force.

Barnes-Hut is the same algorithm as the original `Square` / `addTGForces`:

- The universe is split recursively into four quadrants (`NE`, `NO`, `SE`, `SO`) until a
  node holds fewer than two objects. Each node stores its mass and center of mass.
- An object walks the tree; for each child of a node at distance `r`, if
  `child.size / r < theta` the whole child acts as a **point mass**
  (`//puntual particle`), otherwise the walk goes deeper.
- The tree is built from the **previous** positions, so walking it in parallel is safe.
- `VirtualGravityForce` objects are **pooled**: each object keeps its list and reuses
  the first `gCount` entries every step instead of allocating new ones.
- **Fixed bug from the original:** `r` is measured to the *parent's* center of mass, so a
  child node that **contains the object itself** could be taken as a point mass. The
  object was then pulled toward a center of mass a few units away from itself, with a
  huge, fake force. With thousands of particles this averaged out, but with a few big
  bodies it threw moons and planets out of their orbits within minutes. Now a node
  that contains the object is always opened (`Square.holds`).

### Integration

Semi-implicit Euler, as in the original: `updateSpeed` uses the force sum, then
`updatePosition` uses the **new** speed.

### Heat from energy conservation

Every object has a **temperature**. It isn't a visual effect: it comes from the
mechanical energy the forces take away.

1. Each `Force` reports `power`: the heat per unit of time it sends into its object.
   - **Collisions** (`CcColisionForce`, `CPColisionForce`, `PPColisionForce`): the damping
     removes `cNormal·vn² + cTangent·vt²` from the pair's motion (`vn`, `vt`: relative
     speed at the contact). When the normal force is clipped so it never pulls, the
     spring energy that isn't given back counts too. Each body gets **half**.
   - **Drag** (`DampingForce`, atmospheres): removes `c·|v − v_air|²`; a fraction
     `absorbed` heats the body, the rest heats the air.
   - **Conduction** (Fourier) between touching bodies: `conduction · (T_other − T_self)`,
     read from the previous step, so it's symmetric and conserves heat.
   - Gravity, weights and thrusters are conservative or external: no heat.
2. `HeatProcess` (parallel, one object per thread) integrates

   ```
   m · c · dT/dt = Σ power − coolingCoef · surface · (T − T_ambient)      (Newton cooling)
   ```

   with `surface` = perimeter in 2D. Small bodies cool faster than big ones.
3. The canvas colors bodies like a glowing body: own color up to ~700 K, then dark red,
   orange, yellow and white (`Canvas.Thermal`: PhySim gives the temperature, the graphics engine picks the colors), with a halo when hot.

Parameters in `Scene`: `specificHeat`, `coolingCoef`, `ambientTemperature`,
`conduction`. A collision without damping (`cNormal = cTangent = 0`) is perfectly
elastic and makes no heat — the two-blocks benchmark stays cold.

**Checked:** in closed scenes without cooling, the mechanical energy lost
(kinetic + rotational + potential) matches the heat gained (`Σ m·c·ΔT`) within 0.7%
(circles) and 5–7% (polygons). The gap shrinks with smaller `dt` (7.5% → 6.8% → 5.0% for
dt = 0.004, 0.002, 0.001): it's the time discretization (heat is computed with the speed
at the start of the step, the integrator moves with the speed at the end), not lost
energy. `ParallelRunner` still matches `MainRunner` bit for bit, temperatures included.

### Polygons

Besides circles, a scene can hold convex polygons: squares, rectangles,
triangles, regular polygons, or any convex shape given by its vertices or by
lines that follow each other.

```java
s.addObject(Polygon.square(0, 10, 5, 30));             // center, side, angle (degrees)
s.addObject(Polygon.rectangle(-20, 5, 8, 3, 0));       // center, width, height, angle
s.addObject(Polygon.triangle(0, 0, 6, 0, 0, 3));       // three vertices
s.addObject(Polygon.regular(15, 5, 3, 6, 0));          // hexagon: center, radius, sides, angle
s.addObject(Polygon.fromLines(                         // from lines
        new Line(0, 0, 4, 0), new Line(4, 0, 2, 3), new Line(2, 3, 0, 0)));
Polygon floor = Polygon.rectangle(0, -5, 200, 10, 0);
floor.setFixed(true);                                  // walls, floors, ramps
```

**Mass, center of mass and inertia by integration.** The polygon's bounding box is
cut into `SAMPLES × SAMPLES` (200 × 200) tiny squares; every square whose center is
inside the polygon adds its infinitesimal mass `dm = density · dA`. Then, just like
the center of mass of a Barnes-Hut node:

```
mass = Σ dm        CoM = Σ dm·x / Σ dm        I = Σ dm·|x|² − mass·|CoM|²
```

Against the exact formulas: square, rectangle and triangle come out exact; a
hexagon is off by 0.1% in mass and 0.2% in inertia (its slanted edges are
approximated by tiny squares).

**Polygons rotate.** A contact that pushes away from the center of mass makes a
torque. `Force` has a `torque`, `ObjectSim` sums it (`sumTorque`), and `Polygon`
integrates `ω += dt · τ / I` and `angle += dt · ω` after the linear speed and position.
A box dropped on a corner tips over and comes to rest flat.

**Collisions with lines** (`Line`, `Contact`):

| Force | Pair | How the contact is found |
|---|---|---|
| `CcColisionForce` | circle–circle | unchanged |
| `CPColisionForce` | circle–polygon | closest point of the polygon's lines to the circle's center; if the center is inside, the circle is pushed out through the nearest line |
| `PPColisionForce` | polygon–polygon | intersection of every line of one polygon with every line of the other (see below) |

Polygon–polygon contact, step by step:

1. Intersect each line of `a` with each line of `b` (`P1 + t·r = Q1 + u·s`, with `0 ≤ t, u ≤ 1`).
2. The two crossing points farthest apart form the **chord** of the overlap; the
   normal is perpendicular to it.
3. For convex shapes, the overlap region is itself a polygon whose corners are
   exactly the crossing points plus the vertices of each polygon that are inside the
   other. Its **centroid** is the contact point, and its **area / chord length** is the
   depth (average thickness).

Because the contact sits at the centroid of the overlap, the side that sinks deeper
pushes harder, and that torque is what straightens a tilted box.

The force is the same spring–damper as between circles: `k · depth` along the normal,
minus `cNormal` and `cTangent` times the relative speed **at the contact point**
(`v + ω × r` for a polygon). It only pushes, never pulls.

**Parallel-safe, like everything else.** A polygon computes its world vertices and
bounding box in `savePrev()`, during its own `PrevProcess`; the other objects read
only those. Both sides of a contact compute the same `Contact` from the previous
state (lower id first), so the two forces are exactly opposite. `ParallelRunner`
still matches `MainRunner` bit for bit with polygons in the scene.

**Finding contacts with big shapes.** A polygon can cover many grid cells. In the
sequential `CellProcess`, every polygon is registered in **all** the cells under its
bounding box (`Grid.polyCells`). A circle still looks only at its 3×3 cells, and a
polygon looks at the cells under its own bounding box (plus one ring).
Fixed polygons don't compute contacts: only the moving bodies push against them.

### Axles

`Axle` joins two bodies at a point (a revolute joint): the point stays shared, each
body keeps turning around it. Like every force in PhySim it's a spring + damper between
the two anchor points (`stiffness`, `damping`), computed by each body (`AxleForce`) from
the previous state of both, so both sides are exactly opposite and it runs in parallel.
On top of that, the **rotational versions of the forces**, on the relative spin:

| Linear | Rotational, on the axle |
|---|---|
| `LinearForce` | **motor**: torque toward `motorSpeed`, at most `motorTorque` |
| `DampingForce` | **`rotDamping`**: torque against the relative spin (bearing friction); makes heat |
| spring | **`rotSpring`**: torque back to `restAngle` |

Bodies joined by an axle don't collide with each other (`noCollide`).

```java
Polygon chassis = Polygon.rectangle(0, 3, 7, 1.6f, 0);
Polygon wheel = Polygon.regular(-2.6f, 1.35f, 1.3f, 24, 0);   // polygons spin, circles don't
s.addObject(chassis);
s.addObject(wheel);
Axle a = s.addAxle(new Axle(chassis, wheel, -2.6, 1.35));     // through the wheel's center
a.motorTorque = 80;    // at most
a.motorSpeed = -12;    // rad/s, clockwise = forward
a.rotDamping = 0.5f;
```

`./run.sh 7` (`Car.java`): a chassis and two 24-sided wheels with motors on both axles,
on a ground of fixed quads following hills. Checked headless: it reaches the motor's
speed (12 rad/s × 1.3 m ≈ 15.6 m/s), climbs the 29° hill, takes the bump, the dip and
the rolling hills, and stops against the wall; the axles stay together within 1 cm.
Grip comes from the tangential damping (`cTangent`): there's no static friction yet.

### Triggers (scripts)

A trigger is plain Java code (a lambda) that runs when something happens. The
triggers are checked by `TriggerProcess`, the **last physics task of each step, on a
single thread**: nothing else of the step is running, so a script may change the
scene freely (add or remove objects, change forces, hide something...) without races.

There are **two kinds**, so it's always clear who a script belongs to:

| | **Object trigger** | **Static trigger** |
|---|---|---|
| Made from | the object: `ball.onCollision("wall", ...)` | the scene: `scene.onCollision("fire", "fuel", ...)` |
| Belongs to | that object: it goes away when the object is removed | the scene (nobody) |
| In the script | `e.self` = the object; `e.other` = what it touched | `e.self` = `null`; a collision's sides in `e.a`, `e.b` |
| Use it for | the behavior of one object ("this particle burns out", "this box breaks") | rules of the whole world ("fire lights fuel", "every 2 s spawn...") |

An object's triggers can be made before it's in a scene: they start when it's added
(`after` counts from then).

| Event | Fires | Object trigger | Static trigger |
|---|---|---|---|
| `OnCondition` | when a condition on any attribute **becomes** true (`everyStep = true`: every step while it holds) | `o.onCondition(() -> o.getY() < 0, e -> ...)` | `s.onCondition(() -> s.time > 5, e -> ...)` |
| `OnCollision` | when two objects **start** touching | `o.onCollision(other, ...)`, `o.onCollision("tag", ...)` | `s.onCollision(a, b, ...)`, `s.onCollision("tagA", "tagB", ...)` |
| `OnTime` | once after a delay, or every `period` | `o.after(0.3f, ...)`, `o.every(1, ...)` | `s.onTime(2, ...)`, `s.after(0.1f, ...)`, `s.every(0, 0.5f, ...)` |
| `OnStep` | every step | `o.onStep(e -> ...)` | `s.onStep(e -> ...)` |

Every script receives an `Event`: `e.scene`, `e.time`, `e.trigger` and the objects above.
`once = true` fires a single time; `t.isStatic()` tells the kind. A script that throws
is turned off and its error printed; the simulation goes on.

What a script can do with an object:

| | |
|---|---|
| `s.remove(o)`, `s.remove(id)`, `s.get(id)`, `s.withTag("fuel")`, `s.addObject(o)` | remove / find / create objects (the neighbors rebuild their collisions next step) |
| `o.getId()`, `o.tag` | its id; a free label to recognize it in scripts |
| `o.visible` | `false`: the canvas doesn't draw it |
| `o.setCollidable(false/true)` | drops all its collision forces (and the neighbors' with it) / rebuilds them |
| `o.sensor` | it notices contacts (`OnCollision`, `touching()`) but doesn't push nor is pushed |
| `o.touching()` | the objects it's touching this step |
| `o.addForce(f)`, `o.getForces()` | change its forces |
| `o.setPosition`, `o.setSpeed`, `o.setState`, `o.setTemperature` | move it, push it, heat it |

```java
// OBJECT trigger of the flame: the fuel it touches is replaced by hot, fast particles
flame.onCollision("fuel", e -> {
    e.scene.remove(e.other);
    for (int k = 0; k < 2; k++) {
        Circle c = new Circle(0.125f, (float) e.other.getX(), (float) e.other.getY());
        c.tag = "fire";
        c.setTemperature(2600);
        c.setSpeed(40 * Math.cos(Math.PI * k), 40 * Math.sin(Math.PI * k));
        e.scene.addObject(c);
        c.after(0.3f, e2 -> e2.self.tag = "smoke");                    // object trigger of c
        c.onCondition(() -> c.getY() > 30, e2 -> e2.scene.remove(e2.self));
    }
});
// STATIC trigger: a rule of the world, between tags
scene.onCollision("fire", "fuel", e -> e.scene.remove(e.b));
```

**`./run.sh 8` (`Engine.java`): a 4-stroke engine.** The bodies are only a crank
(heavy flywheel), a connecting rod and a piston joined by axles inside a cylinder;
the piston has `fixedRotation` (it slides, never turns). The physics knows nothing
about engines; the triggers do the rest:

- **starter**: the crank's axle motor turns it; `onTime(1.5 s)` turns it off.
- **cam** (`onStep`): moves the intake and exhaust valves from the crank angle
  (cycle of 720°). The valves are fixed bodies moved by the script; closed, they plug
  their port.
- **injector** (`every`): while the intake valve is open, fuel particles come in
  around it.
- **spark** (two `onCondition`s on the crank angle): just after the top dead center
  the flame becomes visible and collidable; a bit later, invisible and non-collidable
  again. It's a sensor: it lights the fuel without pushing it.
- **combustion** (`flame.onCollision("fuel")`, an object trigger, and the static
  `scene.onCollision("fire", "fuel")`): the
  fuel is removed and hot, fast "fire" particles with the same mass appear in its
  place; they light the fuel they touch, so the **flame front spreads** through the
  chamber. Each one has its own `after(0.3 s)` that turns it into inert burned gas.
- **blowdown** (`onCondition` when the exhaust valve opens): the burned gas keeps only
  25% of its speed (its pressure drops into the exhaust pipe); while the valve is
  open, the gas near it goes out (**exhaust flow**, every step).

**Checked headless, comparing with and without fuel:** with fuel it speeds up from
the starter's 6 rad/s to ~8.5 rad/s against its load (`friction = 3`); with
`fuelPerCycle = 0` the same engine slows down. Work of the gas on the piston per
stroke is measured too: the power stroke gives more than compression + exhaust take.
The parameters are at the top of `Engine.java` (`fuelPerCycle`, `idleFuel`,
`explosionSpeed`, `sparkAt`, `blowdown`, `friction` = the load, `flywheelDensity`...).
The `"throttle"` input (0..1, see IO) sets how much fuel comes in per cycle.

Lessons from building it (they apply to any particle engine, and to any script that
creates objects):
- **Measure against a control.** A heavy flywheel keeps turning for a long time on
  the starter's energy alone; the first version "ran" that way while the explosions
  gave nothing. Only the run without fuel showed it.
- **Create objects without overlap.** Two circles that appear overlapping are a
  compressed spring: its energy comes out of nowhere. The injector only creates fuel
  where there's room, the fire particles fit inside the fuel particle they replace,
  and the flame is a `sensor` (appearing on top of the gas it would launch particles
  through the walls).
- **The burned gas must leave.** If it stays, it's a spring: it gives back in the
  exhaust and compression strokes what it pushed in the power stroke. Hence the
  blowdown and the exhaust flow.
- **Combustion must beat compression.** The piston moves at ~18 units/s; if the gas
  isn't much faster, compressing it costs as much as the explosion gives. And with an
  almost instant combustion the spark goes *after* the top dead center, or it pushes
  the piston backwards.
- **Fast particles need stiff walls.** A particle penetrates `v·sqrt(m/k)`; the engine
  uses `collisionK = 20000` with `step = 0.00025`.

### The motorcycle

**`./run.sh 9` (`Moto.java`)** — the engine moves a motorcycle through a real
drivetrain: clutch, 4-speed gearbox and chain, with brakes.

| Key | |
|---|---|
| W / ↑ / Space (hold) | throttle |
| C / Shift (hold) | clutch lever |
| E / Q, or 0–4 (0 or N = neutral) | gear up / down |
| S / ↓ (hold) | front brake |
| A / ← (hold) | rear brake |
| R (hold) | starter (after a stall; it drains the battery) |

```
crank ─[clutch]─ input shaft ─[selected gear pair]─ output shaft ─[chain]─ rear wheel
```

- **Three worlds, one runner** with the same `step`: the engine (gas, no gravity,
  elastic), the bike (gravity, tire grip, air drag) and the gearbox (`Gearbox.java`).
- **The shafts are real bodies** that turn, with their own inertia, pinned by axles in
  the gearbox's scene. **Each link is a trigger** that puts equal and opposite torques
  on its two sides from how much they slip: *clutch* (crank ↔ input shaft, as hard as
  the clutch is engaged), *gear* (input ↔ output through the selected pair,
  `ratios = {N, 1.2, 0.75, 0.5, 0.33}` crank turns per wheel turn; none in N), *chain*
  (output shaft ↔ rear wheel, counted relative to the chassis, with the reaction on
  the chassis where the engine is mounted). Everything is connected both ways: the
  engine pushes the wheel and the wheel holds the engine back.
- **Clutch**: the lever (input `"clutch"`) and the gear shifts open it; letting go it
  closes in 0.8 s, slipping meanwhile. Braking doesn't touch it.
- **Brakes**: dry friction on each wheel's axle (`Axle.rotFriction`, new: a constant
  torque against the relative spin, smoothed near zero), so they hold the bike even
  stopped. The front one is weaker: stronger, the bike flips over the front wheel.
- **Inputs through IO**: `io` (engine scene) takes `"throttle"`, `"starter"`;
  `controls` (bike scene) takes `"gear"`, `"clutch"`, `"frontBrake"`, `"rearBrake"`.
- **Insets**: the engine, and the gearbox: the clutch basket turns with the crank and
  the drum with the input shaft (you see them slip or turn together), 4 input gears
  turn with the input shaft and the 4 output gears mesh with them; the engaged pair
  lights up and the selector (red) slides to it; in N it sits apart.
- **Rider and decorations** (with a helmet): pieces without collisions placed every
  step on the chassis by an `onStep` script; the throttle twists the hand and leans
  him forward.
- The bike uses a lighter flywheel than the engine alone (`Moto.flywheel = 0.3`):
  with the heavy one the flywheel stored ~30× the bike's energy at full speed, and the
  wheel could hardly slow it down.

- **Battery and alternator** (triggers in `Engine`): the starter drains the battery
  (6%/s); the alternator charges it with the rpm (0.008%/s per rpm, above 20 rpm).
  Below 30% the starter cranks weaker and slower; empty, it doesn't crank (only the
  relay clicks). The starter has a freewheel (`Axle.motorOneWay`): it pushes, never
  brakes the engine.
- **Sound** (triggers that drive `Audio`, see below): the engine's "put-put" from the
  rpm, the starter's whine while it cranks, a click with a dead battery. The engine
  here turns at 50–110 rpm, too slow to be heard as a tone, so the sound uses the
  range of a real small bike (~1400 rpm at idle up to ~6000).

Checked headless: speeds 1st ~5, 2nd ~11, 3rd ~18, 4th ~30 km/h, with crank ≈ input
shaft ≈ ratio × output shaft ≈ wheel at every moment (they slip only while shifting).
Braking in 4th **with the clutch in**: the wheel holds the engine back, 88 rpm →
**stall** in ~4.5 s; **clutch pulled**: the bike stops from 30 km/h in ~1.5 s and the
engine keeps running. After a stall: N and R restart it. ~90 µs per step.

### Sound (`Audio`)

A mixer outside the scenes, on its own thread: scripts start, stop and tune
**voices**, it adds them up and sends them to the speakers. It never touches the
simulation. Without an audio device it stays silent (one message).

```java
EngineVoice engine = new EngineVoice();
s.onCondition(() -> rpm() > 8, e -> Sound.play(engine));
s.onCondition(() -> rpm() <= 8, e -> Sound.stop(engine));        // fades out, no click
s.every(0, 0.02f, e -> engine.rpm = 1400 * Math.pow(rpm() / 55, 2));
s.onCollision(ball, "wall", e -> Sound.click());
s.onCondition(() -> battery < 10, e -> Sound.beep(880, 0.2));
```

| | |
|---|---|
| `Sound.play(v)`, `Sound.stop(v)` | start / fade out a voice (playing it again while it sounds does nothing) |
| `Sound.beep(freq, s)`, `Sound.click()` | one-shot sounds |
| `EngineVoice` | single-cylinder 4-stroke: a pop every two turns; `rpm`, `load` (throttle) |
| `StarterVoice` | electric starter cranking a small engine; `voltage` (0..1) |
| `Voice` | extend it: `next()` gives one sample (-1..1) at `Sound.RATE`; `finished()` for one-shots |
| `Sound.record()` | sends everything to a recording instead (`advance(s)`, `saveWav(path)`) |

`./run.sh render moto_cpu` also writes the ride's sound (`demos/moto_cpu.wav`) and a
video with sound (`demos/moto_cpu.mp4`).

## Runners

| Runner | How it runs the tasks |
|---|---|
| `MainRunner` | Every task in order on its own thread. The reference. |
| `ParallelRunner` | Same order; tasks with `parallel = true` are spread over an `ExecutorService`: by the task's own **groups** (clusters) or by **slicing** the objects into chunks (`chunk`, default `objects / (threads × 4)`). Barrier after each task. Works with a fixed pool or with virtual threads. |
| `GpuRunner` | Same idea on the GPU: each task is a compute shader, recorded into a Vulkan command buffer with a barrier after each one. |

```java
Scene s = Planets.earthTheia(45, 0.6f, 25, 1.6f);
MainRunner runner = new ParallelRunner(s, 0);   // or new MainRunner(s, 0)
new PhySimCanvas(s, 16).start();            // a graphics engine: its own thread, reads only
new Thread(runner).start();
```

## GPU (Vulkan)

The GPU path keeps the same structure — a scene with a task list, a runner that owns
it, a canvas that only reads — and the same rule (write only yourself, read `prev` of
the others). What changes is the data layout and how each task is computed.

| CPU | GPU | Shader |
|---|---|---|
| `Scene` (objects) | `GpuScene` (flat arrays: `x, y, vx, vy, mass, radius`) | — |
| `PrevProcess` | `GpuPrevProcess` | `prev.comp` |
| `CellInfoProcess` + `CellProcess` | `GpuCellProcess` | `insert.comp` |
| `TreeProcess` | `GpuTreeProcess` | `leaf.comp`, `reduce.comp` |
| `GravityProcess` | `GpuGravityProcess` | `gravity.comp` |
| `CollisionProcess` | `GpuCollisionProcess` | `collision.comp` |
| `ForceProcess` + `HeatProcess` + `SpeedProcess` + `PositionProcess` | `GpuForceProcess` | `integrate.comp` |
| `MainRunner` / `ParallelRunner` | `GpuRunner` | — |
| `PhySimCanvas` | `PhySimGpuCanvas` | — |

How each piece works on the GPU:

- **One thread per particle.** Buffers `cur` and `prev` hold `(x, y, vx, vy)`;
  `prev.comp` copies one into the other, exactly like `PrevProcess`.
- **Grid rebuilt every step.** A dense grid of cells of size 2 covering
  `[-2048, 2048)`: the counters are cleared and each particle claims a slot in its cell
  with an atomic add (up to 8 per cell). No sequential part left.
- **Collisions without stored forces.** Each particle loops over the particles of its
  3×3 cells and adds the `CcColisionForce` formula directly.
- **Quadtree as a pyramid.** Leaves of 8×8 units sum their cells; each upper level merges
  4 nodes of the level below (one dispatch per level). `gravity.comp` walks it with an
  explicit stack, using the **same criterion** as `addTGForces` (`size / r` against
  `theta`, with `r` to the parent's center of mass). When a node contains the particle
  itself, the particle subtracts its own mass. Gravity is softened at short range
  (`eps2`).
- **Batches.** `GpuRunner` records `stepsPerBatch` steps (10) into one command buffer,
  submits it, waits, and downloads positions and temperatures for the canvas.
- **Heat, same model.** `collision.comp` also adds each pair's dissipated power (half per
  particle) and **Fourier conduction** with every touching neighbor, and counts the
  contacts. `integrate.comp` integrates the temperature with Newton cooling **only for
  the exposed part** of a particle: one with `buriedContacts` (5) or more touching
  neighbors is inside the planet and only conducts, so a hot core stays hot.
- **Thermal pressure.** Above `vaporTemperature` (3000 K) particles push their neighbors
  within one grid cell like a gas, with a force proportional to `T − T_vapor`; the work
  done is taken from (or, when compressed, given back to) the heat. With a very low
  specific heat this coupling is stiff: too much pressure blows up numerically, so it's
  kept moderate (`thermalPressure = 0.01`) and limited to vapor, not molten rock.
- **Initial temperatures.** `GpuScene.addPlanet(..., coreTemp, mantleTemp)` starts the
  core at `coreTemp` and the mantle from `mantleTemp` next to the core down to the
  ambient at the surface.
- **Rendering 100k+ particles.** `PhySimGpuCanvas` writes pixels directly (max blending
  for bodies, additive glow for hot particles, fading trails) instead of drawing
  ovals with Swing.

The Vulkan code is in `Gpu/Vk.java` (instance, device, buffers, pipelines, one descriptor
set shared by all shaders, push constants) and `Gpu/GpuBuffer.java`.

## IO and the Space game

### IO: the door to the engine

Any outside program — a game, a UI, a script — talks to PhySim **only** through
`IO/SimIO`. It never touches `Scene`, `ObjectSim` or a runner:

```
program ──commands──▶ SimIO ──IOInputProcess  (first task of the step)──▶ Scene
program ◀──Snapshot── SimIO ◀──IOOutputProcess (last task of the step)─── Scene
```

- **Commands** (`addCircle`, `addRectangle`, `addThruster`, `setThruster`,
  `addAtmosphere`, `setHeat`, `setState`, `setRotation`, `setTemperature`,
  `setTimeWarp`, `setStep`) can be called
  from any thread. They go into a queue and are applied by `IOInputProcess`, the
  first task of the next step — so "only the runner modifies the scene" still holds.
- **Snapshots** are published by `IOOutputProcess`, the last task of a step (up to
  `publishHz` times per real second): position, speed, angle, spin, radius, mass,
  shape and temperature of every body, plus time and warp. The program only reads them.
- Bodies and forces are referred to by **handles** (ints) that `SimIO` returns
  immediately, even before the body exists in the scene.
- `SimIO` runs the world with a `RealTimeRunner`: each real second it advances
  `timeWarp` simulated seconds, and drops time it can't keep up with
  (`realWarp` says how fast it really goes).

```java
SimIO io = new SimIO(G, dt, k, cNormal, cTangent);  // direct N^2 gravity
io.setHeat(10, 0.067f, 300);                         // specific heat, cooling, ambient
int earth  = io.addCircle(1.2e8, 0, 60000, 3.53e10f, 0, 3162, false);
int rocket = io.addRectangle(1.2e8, 60006.05, 3, 12, 0, 10, 0, 3162);
int engine = io.addThruster(rocket);                 // a LinearForce on the rocket
io.addAtmosphere(rocket, earth, 1, 7000, 1000, 0.08f); // a DampingForce, 8% of its heat to the rocket
io.start();
...
BodyState r = io.snapshot().get(rocket);             // read
io.setThruster(engine, fx, fy, torque);              // write
```

### Space: a small KSP in 2D

```bash
./run.sh game        # or ./run.sh (scene 5)
```

Fly a rocket from Earth's launch pad to orbit, the Moon, and the other planets — and
survive the way back.

| Engine (PhySim) | IO | Game |
|---|---|---|
| direct N² gravity between all bodies, the rocket's collisions with planets (`CPColisionForce`), atmospheric drag (`DampingForce`), heat from energy conservation, integration | commands in, snapshots out | controls, fuel, warp rules, crashes and burning up, flight view, map, HUD, reentry effects |

**Scale** — 1 unit = 1 m, about a tenth of KSP:

| | |
|---|---|
| Rocket | 3 × 12 m `Polygon`, 10 mass units |
| Earth | radius 60 km, surface gravity 9.8 m/s², atmosphere up to 7 km |
| Low orbit | ~730 m/s, ~10 min per revolution |
| Moon | radius 15 km, 600 km from Earth |
| Earth–Sun | 120,000 km, a year is ~2.8 days of game time |
| Others | Venus (thick atmosphere), Mars (thin), Jupiter (radius 300 km) |

Planet masses are tiny next to the Sun's (Earth/Sun = 3·10⁻⁵, like Kerbin/Kerbol) and
moons sit well inside their planet's Hill sphere. Simulated for 23 game days (~128
lunar orbits), all distances stay within 1%. (The first version had planets at 1–7% of
the Sun's mass and the Moon at half Earth's Hill radius: a chaotic system that, together
with the Barnes-Hut bug above, threw the Moon out.)

- **The engine is a `LinearForce`** along the rocket's axis (1.6 g on Earth). Rotating is
  the same `LinearForce` with a torque (reaction wheels); SAS damps the spin.
- **Atmospheres are a variable `DampingForce`**: `c(h) = c0 · e^(−h/H)` below the top,
  relative to the planet's speed. 8% of the energy it removes heats the rocket.
- **Reentry**: the temperature comes from that energy. The rocket's color follows it,
  it leaves a glowing trail and a shock-layer glow on the side facing the air, and it
  **burns up above 2400 K**.

  | Coming back from | Periapsis | What happens |
  |---|---|---|
  | low orbit | +5 km | skims the air: ~460 K, barely slows down (aerobrake in several passes) |
  | low orbit | +2 km | slows down a lot and glows orange (~1700 K) |
  | the Moon (faster) | +2 km | too hot: burns up, come in shallower |

  There are no parachutes: the last few hundred m/s are killed with the engine.
- **Time warp** ×1 … ×100,000. Like KSP, only ×4 while burning or inside an atmosphere.
  The step grows with the warp (never above 1% of the local orbital time scale) and
  stays at 0.01 s near the ground, where the contact is a stiff spring.
- **Map** (`M`): Kepler orbits of every body and of the rocket around the body whose
  sphere of influence it's in, with apoapsis / periapsis, spheres of influence and
  `Tab` to change focus.
- **Rules**: ~3000 m/s of Δv; hitting the ground faster than 12 m/s is a crash;
  `R` puts the rocket back on the pad.
- Planets are drawn as the arc of their surface near the screen (a 240,000-pixel circle
  can't be drawn directly).

| Key | Action |
|---|---|
| `W` / `S` (or `Shift` / `Ctrl`) | throttle up / down |
| `Z` / `X` | full / cut throttle |
| `A` / `D` | rotate |
| `T` | SAS on / off |
| `,` / `.` | time warp down / up |
| `M` | map |
| `Tab` | map focus |
| `R` | back to the launch pad |
| mouse wheel | zoom |

Checked with an autopilot that only uses the IO: the rocket rests on the pad, reaches
a 15 × 58 km orbit with about half the fuel (warming up only to ~320 K on the way up),
the orbit holds at ×1000 warp (periapsis 15.02 → 15.08 km over 5000 s), and the
reentries above behave as listed. One step of the whole solar system costs ~2.2 µs.

## Milky Way + Andromeda

```bash
./run.sh 6          # ~282,000 stars, ~8 ms per step on an RX 570
./run.sh 6 0.6      # fewer stars, faster
```

`Galaxies.java`, on the GPU path with **gravity only** (`GpuScene.collisions = false`:
stars don't collide, the collision pass is skipped).

- **Each galaxy**: an exponential **disk** of stars (bluish for the Milky Way, golden
  for Andromeda), a round **bulge** with mostly random motions, and a **dark matter
  halo** much heavier than the stars. Andromeda is bigger and heavier.
- **The halo is a rigid potential, not particles.** In 2D a halo made of particles is a
  flat, massive disk, and that is gravitationally unstable (a real halo is a hot 3D
  sphere): it bars, spreads out and drags the stars with it. So each halo is a
  logarithmic potential (flat rotation curve) that moves with its galaxy, like in
  Toomre & Toomre (1972). The two halos pull each other, and **dynamical friction**
  brakes them while they overlap, so they merge. Their motion doesn't depend on the
  stars, so `GpuRunner` moves them on the CPU while recording each batch, and every
  GPU step sees them at the right place (`halo0`, `halo1` push constants).
- **Starting in equilibrium**: the stars' speeds come from the gravity **measured on
  the GPU** (`GpuRunner.gravityNow`, one pass of the shaders) plus the halo — in 2D
  `v² = G·M(<r)/r` is wrong, because the pull of the outer rings doesn't cancel — with
  random motions from the Jeans equation (`v_rot² = v_circ² + σ²·dlnΣ/dlnr`). A lone
  galaxy keeps its size for 12,000 steps (25%, 50% and 90% radii unchanged).
- **The encounter**: off-center and prograde. A first close pass (step ~3,300) throws
  long tidal tails, the galaxies fly apart, fall back (~9,800), and merge over shorter
  and shorter passes (~30,000 steps).
- **Drawing**: stars **add** their light (`PhySimGpuCanvas.additive`), so dense regions
  glow; dark matter has no particles to draw.
- Crowded cells: a grid cell keeps at most `slots` (128) stars; the quadtree scales up
  the ones it keeps so every cell still weighs what it should.

## The Earth + Theia scene

`Planets.earthTheia(R, theiaFrac, angleDeg, vFactor)` (CPU) and
`GpuPlanets.earthTheia(...)` (GPU) build the same experiment:

- **Differentiated planets**: a disc with an iron core (`coreFrac` of the radius,
  denser) and a mantle with a color gradient. `theiaFrac` is Theia's area relative to
  Earth's.
- **Launch from physics, not guesses**: the speed at contact is `vFactor × v_esc`
  with `v_esc = √(2GM / (R + r))`. The starting speed comes from energy conservation,
  and Theia's height offset from angular momentum, so the impact happens at
  `angleDeg`. Each body gets its share of the momentum, so the center of mass stays
  at rest.
- **Earth spins** a little.

The GPU version adds what makes it look more realistic at 100k+ particles:

| | Why |
|---|---|
| Particles of different sizes (0.85–1.0) on a jittered hexagonal lattice | Behaves like a fluid instead of a crystal |
| Iron core 2.5× denser | Closer to a real differentiated planet |
| **Settling phase**: 3,000 steps with global drag before the launch | Planets reach equilibrium under their own gravity, so they don't "pulse" when the impact starts |
| `G` scaled with `1 / R`, stiffer `k`, smaller `dt` | Same surface gravity at any size; the high-speed impact stays stable |
| Hot interiors: core 2300 K, mantle from 1400 K to the surface | Conduction between particles, cooling only at the surface |
| Fast-spinning Earth, small fast Theia almost head-on (Ćuk & Stewart 2012) | Violent but realistic: Theia merges instead of leaving as one big clump, the spin flings molten mantle into arms and a moon forms from them; ~40% of the mantle above 1100 K |
| Thermal pressure: rock above 3000 K (vapor) pushes its neighbors like a gas | Vapor expands into a spray instead of staying a compact mass. Its work comes out of the heat (expanding cools), so energy is still conserved |
| `PhySimGpuCanvas.colorByHeat` | Every particle painted by its temperature, so neither planet's own color passes for heat |

Things to try in `Main.java`:

```java
GpuPlanets.earthTheia(250, 0.6f, 25, 1.6f);   // default: grazing hit-and-run
GpuPlanets.earthTheia(250, 0.3f, 45, 1.0f);   // small Theia, classic 45° impact
GpuPlanets.earthTheia(280, 0.9f, 40, 1.3f);   // twin planets
```

## Performance

Measured on an AMD Ryzen 7 5700G (8 cores / 16 threads) and a Radeon RX 570 (4 GB).

**CPU** (`./run.sh bench`, results identical to `MainRunner` in every case):

| Scene | `MainRunner` | `ParallelRunner` (16 threads) |
|---|---|---|
| Two blocks, 7,200 circles | 26.0 ms/step | **5.5 ms/step (×4.8)** |
| Two blocks + Barnes-Hut gravity, 3,200 circles | 32.8 ms/step | **9.8 ms/step (×3.4)** |

Fixed pool and virtual threads perform within a few percent of each other.
Where the time goes (single-threaded, collision scene): `CollisionProcess` ~21 ms,
`ForceProcess` ~5 ms, everything else under 1 ms — the parallel tasks are almost all
of the work.

**GPU** (`./run.sh gpubench`, Earth + Theia):

| Earth radius | Particles | ms/step |
|---|---|---|
| 45 | 2,943 | 0.7 |
| 100 | 14,497 | 0.9 |
| 180 | 46,971 | 1.7 |
| 250 | 90,679 | 2.7 |
| 350 | 177,721 | 4.9 |
| 400 | 232,083 | 6.0 |

GPU timings vary between runs (clock ramp-up); the first run after boot can be ~2×
slower. Below ~15k particles the GPU time is dominated by fixed costs (clearing the
grid, building the pyramid), so the CPU path is fine for small scenes.

## Extending

**A new scene** — fill a `Scene` and pick a runner:

```java
Scene s = new Scene();
s.setGravity(0.0f);                 // "Earth" gravity along Y
s.setGravityOpt(true);              // gravity between objects (adds Tree + Gravity tasks)
s.collisionK = 60.0f;               // collision stiffness and damping
s.cNormal = 0.4f;
s.cTangent = 0.15f;
ArrayList<Circle> moon = s.addPlanet(0, 0, 20, 0.5f, 2.0f,
        Color.ORANGE, Color.GRAY, Color.LIGHT_GRAY);
Scene.push(moon, 1.0f, 0.0f);
s.addSquareOfCircles(10, 2.0f, -60.0f, 0.0f, 0.5f);  // N (even), separation, x, y, vx
```

**A new task** — extend `SimProcess` and add it to `tasks`:

```java
// Read-only task: center of mass of the whole scene, once per step.
public class CenterOfMassProcess extends SimProcess {
    public double x, y;

    public CenterOfMassProcess(Scene s) {
        super(s);
        parallel = false;           // touches shared fields -> sequential
    }

    @Override
    public void run() {
        double sx = 0, sy = 0, m = 0;
        for (ObjectSim o : s.objects.values()) {
            sx += o.getX() * o.getMass();
            sy += o.getY() * o.getMass();
            m += o.getMass();
        }
        x = sx / m;
        y = sy / m;
    }
}

s.tasks.add(new CenterOfMassProcess(s));
```

A task that only writes to the object it receives can stay `parallel = true` and
implement `update(o)`; to choose your own groups, override `groups()`.

**A new GPU task** — write `shaders/mytask.comp` (include `common.glsl`), add
`"mytask"` to the pipeline list in the `GpuRunner` constructor, and create a
`GpuProcess` whose `record` calls `r.dispatch(cmd, "mytask", s.n, 0)`.

## Project structure

```
PhySim/
├── run.sh                    Compile shaders + Java, run
├── PhySimCore/               THE ENGINE (no graphics, no sound)
│   ├── Sim/                      Data
│   │   ├── Scene.java            Objects, grid, quadtree, parameters, task list
│   │   ├── ObjectSim.java        Mass, speed, prev state, forces, cell, gravity walk, temperature
│   │   ├── Circle.java           Circle (color is just data: Rgb)
│   │   ├── Force.java, LinearForce.java
│   │   ├── CcColisionForce.java  Circle-circle spring + damping
│   │   ├── Polygon.java          Convex polygon: integration, rotation, factories
│   │   ├── Line.java             Segment math: intersection, closest point
│   │   ├── Contact.java          Contact point, normal and depth (circle/polygon)
│   │   ├── CPColisionForce.java  Circle-polygon
│   │   ├── PPColisionForce.java  Polygon-polygon
│   │   ├── DampingForce.java     Variable damping around a body (atmospheres), heats
│   │   ├── Axle.java, AxleForce.java  Revolute joint with motor, rotational damping and spring
│   │   ├── GravityForce.java     Direct N^2 gravity
│   │   ├── VirtualGravityForce.java  Gravity toward a quadtree node
│   │   ├── Grid.java, Cell.java, Cord.java  Sparse grid, dirty cells, clusters
│   │   ├── Square.java           Barnes-Hut quadtree
│   │   ├── Rgb.java              Colors as data (int 0xAARRGGBB)
│   │   ├── SceneCheck.java       Max difference between two scenes (race check)
│   │   ├── GpuScene.java         Flat arrays for the GPU + planet builder
│   │   └── Body.java             A range of particles (one planet)
│   ├── Process/                  Tasks
│   │   ├── SimProcess.java       Base CPU task: update(o), parallel, groups()
│   │   ├── PrevProcess … PositionProcess   The CPU tasks (incl. HeatProcess)
│   │   ├── TriggerProcess.java   Last task of a step: checks triggers, runs scripts
│   │   ├── GpuProcess.java       Base GPU task: record(runner, commandBuffer)
│   │   └── GpuPrevProcess … GpuForceProcess   The 6 GPU tasks
│   ├── IO/                       The door between a program and the engine
│   │   ├── SimIO.java            Commands in (queued), snapshots out, handles
│   │   ├── IOInputProcess.java   First task of a step: applies the commands
│   │   ├── IOOutputProcess.java  Last task of a step: publishes a Snapshot
│   │   └── Snapshot.java, BodyState.java
│   ├── Script/                   Triggers: Java code that runs when something happens
│   │   ├── Trigger.java          Base: owner (object trigger) or none (static), script, once
│   │   ├── OnCondition.java, OnCollision.java, OnTime.java, OnStep.java
│   │   ├── Script.java, Condition.java   The lambdas: e -> ..., () -> ...
│   │   ├── Event.java            What a script receives: scene, time, self/other or a/b
│   │   └── Contacts.java         Pairs touching this step (for OnCollision)
│   ├── Runner/
│   │   ├── MainRunner.java       One thread
│   │   ├── RealTimeRunner.java   Keeps pace with the clock × timeWarp
│   │   ├── ParallelRunner.java   Executor: slicing or groups, barrier per task
│   │   ├── GpuRunner.java        Vulkan: batches of steps, readback
│   │   └── CanvasRunner.java     The contract of any graphics engine: own thread, reads only
│   └── Gpu/
│       ├── Vk.java               Minimal Vulkan compute (LWJGL)
│       └── GpuBuffer.java
├── PhySimCanvas/             DEFAULT GRAPHICS ENGINE (Java/Swing)
│   └── Canvas/
│       ├── PhySimCanvas.java     CanvasRunner for Scene: trails, heat glow, follow camera
│       ├── PhySimGpuCanvas.java  CanvasRunner for GpuScene: pixels for 100k+ particles
│       ├── Shapes2D.java         How each object is drawn (from its public state)
│       └── Thermal.java          Glowing-body colors by temperature
├── PhySimAudio/              SOUND (an output, like the canvas)
│   └── Audio/
│       ├── Sound.java            play / stop / beep / click, live line or recording (.wav)
│       ├── Voice.java            Base: one sample at a time, fade out on stop
│       └── EngineVoice, StarterVoice, Beep, Click
├── Examples/                 Scenes and programs using the modules
│   ├── Main.java                 Entry point: scenes 0–9
│   ├── Planets.java, GpuPlanets.java   Earth + Theia (CPU / GPU)
│   ├── Shapes.java               Polygons + circles in a box with ramps
│   ├── Car.java                  A car with motorized axles over hills
│   ├── Engine.java               A 4-stroke engine driven by triggers
│   ├── Moto.java, Gearbox.java   The engine moving a motorcycle: clutch, gears, chain, brakes, IO
│   ├── Galaxies.java             Milky Way + Andromeda (GPU)
│   ├── Bench.java, GpuBench.java Benchmarks
│   ├── Render.java               Headless GIF / WAV / MP4 rendering (ffmpeg)
│   └── Game/                     Space: a 2D KSP-like game, uses only IO
├── shaders/                  GLSL compute shaders (common.glsl + one per task)
├── lib/                      LWJGL 3.3.6 jars
└── demos/                    GIFs, WAV, MP4
```

## Known limitations

- 2D only. Polygons must be **convex** (a concave shape can be built from several
  convex ones in the future). The original `Block`, `SpringForce` and `DampingForce`
  were not carried over.
- Triggers run on one thread at the end of the step: cheap checks on hundreds of
  objects are nothing, but a heavy script slows every step. In the engine the "gas" is
  particles bouncing (its pressure is real, from collisions), but the intake doesn't
  suck: the injector creates the fuel next to the open intake valve, and the flow out
  of the exhaust valve is a rule (gas near the open valve leaves), not particles
  squeezing through it.
- Circles don't rotate, so the tangential (friction) force between a circle and a
  polygon doesn't conserve angular momentum exactly (about 1–2% in a free collision).
  Linear momentum is conserved exactly.
- There is no static friction: tangential damping only slows sliding down, so a body
  on a ramp creeps down slowly.
- Polygons run on the CPU only; the GPU path is circles only.
- Big circles (planets) collide with polygons, but not yet with small circles.
- Space game: planets don't spin; the rocket's mass doesn't drop as it burns fuel;
  drag is linear in speed (a damping force), not quadratic; no parachutes.
- Heat: the energy bookkeeping is off by a few % from the time discretization (smaller
  `dt` → closer). Heat is split half and half between colliding bodies whatever their
  size, so a small body hit by a big one heats much more (like a pebble under a hammer).
- Objects can't be added or removed while a runner is running.
- `addSquareOfCircles` only creates circles when `N` is even (original behavior).
- GPU: the domain is `[-2048, 2048)`; particles outside stop colliding and stop
  attracting, though they still feel the gravity of the rest. A cell keeps at most 8
  particles; extra ones are ignored for that step.
- GPU results are close to, but not bit-identical with, the CPU: the GPU sums floats in a
  different order and uses softened gravity.
- Simulation and canvas run on different threads without locking; the canvas may draw a
  frame that mixes two steps (harmless for viewing).

## License

PhySim is released under the [MIT License](LICENSE).

The jars in `lib/` are [LWJGL](https://www.lwjgl.org/) 3.3.6 (BSD 3-Clause), unmodified. Its license
and those of its components (libffi, liburing, Khronos) are in [`lib/licenses/`](lib/licenses).

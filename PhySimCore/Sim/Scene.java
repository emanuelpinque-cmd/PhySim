package Sim;

import Process.*;
import Runner.MainRunner;
import Script.*;

import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

// The Scene only holds data and its task list. It doesn't advance by itself:
// its MainRunner walks "tasks" and runs them.
public class Scene {
    LinearForce gravity = new LinearForce(0.0f, -9.8f);
    public float time = 0.0f;
    public float step = 0.1f;
    public Boolean isRunning = true;
    // concurrent: scripts add and remove objects while the canvas is drawing them
    public ConcurrentHashMap<Integer, ObjectSim> objects = new ConcurrentHashMap<>();
    public ArrayList<Polygon> polygons = new ArrayList<>();
    // circles bigger than a grid cell (planets): found by bounding box, not by cell
    public ArrayList<Circle> bigCircles = new ArrayList<>();
    public CopyOnWriteArrayList<Axle> axles = new CopyOnWriteArrayList<>();
    // scripts that run when something happens (checked by TriggerProcess)
    public ArrayList<Trigger> triggers = new ArrayList<>();
    // named values set from outside through IO (e.g. "throttle"), read by scripts
    public ConcurrentHashMap<String, Float> inputs = new ConcurrentHashMap<>();
    // goes up every time an object is added or removed (the runners cache the object list)
    public int version = 0;

    // simulated seconds per real second, used by RealTimeRunner
    public float timeWarp = 1.0f;
    Integer lastObjectId = 0;
    Grid actualGrid;

    // gravity between objects: Barnes-Hut (many particles) or direct N^2 (few bodies)
    public boolean gravityOpt = false;
    public boolean directGravity = false;
    public float G = 0.1f;
    public float universeSize = 4096.0f;
    public Square universe;

    // heat: specific heat (per mass), Newton cooling to the ambient (per unit of
    // surface), and conduction between touching bodies (Fourier)
    public float specificHeat = 1.0f;
    public float coolingCoef = 0.01f;
    public float ambientTemperature = 300.0f;
    public float conduction = 0.0f;

    // stiffness and damping of circle-circle collisions
    public float collisionK = 10.0f;
    public float cNormal = 0.0f;
    public float cTangent = 0.0f;

    // the runner assigned to this scene (set by MainRunner when created)
    public MainRunner mainRunner;
    public ArrayList<SimProcess> tasks = new ArrayList<>();
    // extra tasks that run before / after the physics of each step (e.g. the IO)
    public ArrayList<SimProcess> firstTasks = new ArrayList<>();
    public ArrayList<SimProcess> lastTasks = new ArrayList<>();

    public Scene() {
        actualGrid = new Grid(this);
        buildTasks();
    }

    // tasks of one step, in order
    public void buildTasks() {
        tasks.clear();
        tasks.addAll(firstTasks);
        tasks.add(new PrevProcess(this));       // saves the previous state
        tasks.add(new CellInfoProcess(this));   // new cell of each object
        tasks.add(new CellProcess(this));       // moves in the grid (sequential)
        if (gravityOpt) {
            tasks.add(new TreeProcess(this));   // builds the quadtree (sequential)
            tasks.add(new GravityProcess(this));// virtual forces from the quadtree
        }
        tasks.add(new CollisionProcess(this));  // collisions per cell cluster
        tasks.add(new ForceProcess(this));
        tasks.add(new HeatProcess(this));       // temperature from the energy removed
        tasks.add(new SpeedProcess(this));
        tasks.add(new PositionProcess(this));
        tasks.add(new TriggerProcess(this));    // scripts (single thread, after the physics)
        tasks.addAll(lastTasks);
    }

    public void setGravityOpt(boolean on) {
        gravityOpt = on;
        if (on) directGravity = false;
        buildTasks();
    }

    // direct gravity: every object gets a GravityForce (computed in ForceProcess)
    public void setDirectGravity(boolean on) {
        directGravity = on;
        if (on) gravityOpt = false;
        buildTasks();
        for (ObjectSim o : objects.values()) {
            boolean has = o.forces.stream().anyMatch(f -> f instanceof GravityForce);
            if (on && !has) o.addForce(new GravityForce());
            if (!on) o.forces.removeIf(f -> f instanceof GravityForce);
        }
    }

    public void addObject(ObjectSim o) {
        o.addForce(new LinearForce(0.0f, gravity.compY * o.mass));
        objects.put(lastObjectId, o);
        if (Double.isNaN(o.temperature)) o.temperature = ambientTemperature;
        o.prevTemperature = o.temperature;
        o.Objectid = lastObjectId;
        o.actualScene = this;
        o.actualGrid = actualGrid;
        o.initializeCell();
        if (directGravity) o.addForce(new GravityForce());
        if (o instanceof Polygon p) {
            polygons.add(p);
            actualGrid.buildPolyCells();
        }
        if (o instanceof Circle c && c.radius > actualGrid.size) bigCircles.add(c);
        lastObjectId++;
        version++;
    }

    // Takes an object out of the scene: out of the grid, its axles, its triggers.
    // The neighbors rebuild their collision forces next step (its cell is marked).
    // Call it between steps or from a script.
    public void remove(ObjectSim o) {
        if (o == null || o.removed) return;
        o.removed = true;
        objects.remove(o.Objectid);
        if (o.actualCell != null) {
            o.actualCell.rmObj(o);
            if (o.actualCell.objects.isEmpty() && actualGrid.garbageCollector) actualGrid.cells.remove(o.actualCell.cord);
            actualGrid.newDirty.add(o.actualCell.cord);
        }
        if (o instanceof Polygon p) {
            polygons.remove(p);
            actualGrid.buildPolyCells();
        }
        if (o instanceof Circle c) bigCircles.remove(c);
        for (Axle a : axles) {
            if (a.a != o && a.b != o) continue;
            a.a.forces.removeIf(f -> f instanceof AxleForce af && af.j == a);
            a.b.forces.removeIf(f -> f instanceof AxleForce af && af.j == a);
            a.a.noCollide.remove(a.b);
            a.b.noCollide.remove(a.a);
            axles.remove(a);
        }
        version++;
    }

    public void remove(int id) { remove(objects.get(id)); }

    public ObjectSim get(int id) { return objects.get(id); }

    // an input set through IO, or "otherwise" if nobody set it
    public float input(String name, float otherwise) { return inputs.getOrDefault(name, otherwise); }

    // all the objects with that tag
    public ArrayList<ObjectSim> withTag(String tag) {
        ArrayList<ObjectSim> out = new ArrayList<>();
        for (ObjectSim o : objects.values()) if (tag.equals(o.tag)) out.add(o);
        return out;
    }

    // ---- Triggers ----

    public <T extends Trigger> T addTrigger(T t) {
        triggers.add(t);
        return t;
    }

    // when the condition becomes true
    public OnCondition onCondition(Condition c, Script script) { return addTrigger(new OnCondition(c, script)); }

    // same, belonging to an object (e.self in the script; it goes away with it)
    public OnCondition onCondition(ObjectSim self, Condition c, Script script) {
        OnCondition t = new OnCondition(c, script);
        t.self = self;
        return addTrigger(t);
    }

    public OnCollision onCollision(ObjectSim a, ObjectSim b, Script script) { return addTrigger(new OnCollision(a, b, script)); }

    public OnCollision onCollision(ObjectSim a, String tagB, Script script) { return addTrigger(new OnCollision(a, tagB, script)); }

    public OnCollision onCollision(String tagA, String tagB, Script script) { return addTrigger(new OnCollision(tagA, tagB, script)); }

    // once, when the simulated time reaches t
    public OnTime onTime(float t, Script script) { return addTrigger(new OnTime(t, 0, script)); }

    // every "period" seconds, starting at t
    public OnTime every(float t, float period, Script script) { return addTrigger(new OnTime(t, period, script)); }

    // after "delay" seconds from now (handy inside a script)
    public OnTime after(float delay, Script script) { return onTime(time + delay, script); }

    // same, belonging to an object (e.self; it doesn't fire if the object was removed)
    public OnTime after(ObjectSim self, float delay, Script script) {
        OnTime t = new OnTime(time + delay, 0, script);
        t.self = self;
        return addTrigger(t);
    }

    public OnStep onStep(Script script) { return addTrigger(new OnStep(script)); }

    public void updateCellS() { actualGrid.moveObjects(objects.values()); }

    public ArrayList<ArrayList<ObjectSim>> clusters() { return actualGrid.clusters; }

    public void initSquare() { universe = new Square(this, universeSize); }

    public void setGravity(float f) { gravity.compY = f; }

    // side of the grid cells (default 4). Small particles want small cells
    // (fewer neighbors to check). Only before adding objects.
    public void setCellSize(float size) { actualGrid.size = size; }

    // join two bodies that are already in the scene with an axle
    public Axle addAxle(Axle j) {
        j.a.addForce(new AxleForce(j, true));
        j.b.addForce(new AxleForce(j, false));
        j.a.noCollide.add(j.b);
        j.b.noCollide.add(j.a);
        axles.add(j);
        return j;
    }

    public void addSquareOfCircles(Integer N, float separation, float posx, float posy, float speedx) {
        float size = N.floatValue() * separation;
        if (N % 2 == 0) {
            for (float i = 1.0f; i <= N; i++) {
                for (float k = 1.0f; k <= N; k++) {
                    Circle c = new Circle(1.0f,
                            (-(separation / 2) - size / 2) + i * separation + posx,
                            (-(separation / 2) - size / 2) + k * separation + posy);
                    c.speedX = speedx;
                    addObject(c);
                }
            }
        }
    }

    // Disc planet with hexagonal packing (particles in contact).
    // Core up to coreFrac of the radius, denser; colors per layer.
    public ArrayList<Circle> addPlanet(float cx, float cy, float radius, float coreFrac, float coreDensity,
                                       int core, int mantleIn, int mantleOut) {
        ArrayList<Circle> out = new ArrayList<>();
        float r = 1.0f;
        float dx = 2 * r;
        float dy = (float) Math.sqrt(3) * r;
        int rows = (int) (radius / dy) + 1;
        for (int j = -rows; j <= rows; j++) {
            float off = (Math.abs(j) % 2) * r;
            for (float px = -radius + off; px <= radius; px += dx) {
                float py = j * dy;
                float d = (float) Math.sqrt(px * px + py * py) / radius;
                if (d > 1.0f) continue;
                Circle c = new Circle(r, cx + px + 0.013f, cy + py + 0.017f);
                if (d < coreFrac) {
                    c.density = coreDensity;
                    c.mass = c.volume * coreDensity;
                    c.color = core;
                } else {
                    c.color = Rgb.mix(mantleIn, mantleOut, (d - coreFrac) / (1 - coreFrac));
                }
                addObject(c);
                out.add(c);
            }
        }
        return out;
    }

    public static float massOf(ArrayList<Circle> body) {
        float m = 0.0f;
        for (Circle c : body) m += c.mass;
        return m;
    }

    public static void push(ArrayList<Circle> body, float vx, float vy) {
        for (Circle c : body) {
            c.speedX += vx;
            c.speedY += vy;
        }
    }

    // rigid spin around (cx, cy)
    public static void spin(ArrayList<Circle> body, float cx, float cy, float omega) {
        for (Circle c : body) {
            c.speedX += -omega * (c.CoMy - cy);
            c.speedY += omega * (c.CoMx - cx);
        }
    }
}

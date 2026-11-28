package Sim;

import java.util.ArrayList;
import java.util.HashMap;

// Rule for parallelism: each step method writes ONLY to this object
// and reads only the previous state of the others (prevX, prevY, prevSpeed).
public abstract class ObjectSim {
    // position and speed in double: a float loses meters at planetary distances
    double CoMx;
    double CoMy;
    float mass;
    float density;
    float volume;
    double speedX;
    double speedY;
    // state of the previous step
    double prevX;
    double prevY;
    double prevSpeedX;
    double prevSpeedY;
    // temperature, from energy conservation: the mechanical energy that the
    // forces remove becomes heat (see Force.power and updateTemperature)
    public double temperature = Double.NaN;
    double prevTemperature;
    double heatPower;

    ArrayList<Force> forces = new ArrayList<>();
    //HashMap with the reference of the objId
    HashMap<Integer, CcColisionForce> cccForces = new HashMap<>();
    // circle-polygon and polygon-polygon contacts, by the other object's id
    HashMap<Integer, Force> contactForces = new HashMap<>();
    // quadtree forces; they are reused, only the first gCount are valid
    ArrayList<VirtualGravityForce> virtualGForces = new ArrayList<>();
    int gCount = 0;
    LinearForce sum = new LinearForce(0.0f, 0.0f);
    float sumTorque = 0.0f;
    Scene actualScene;
    Grid actualGrid;
    Cell actualCell;
    Square actualSquare;
    Boolean isFixed = false;
    Integer Objectid;
    int xCell;
    int yCell;
    ArrayList<ObjectSim> neightbords = new ArrayList<>();
    // bodies this one never collides with (e.g. joined by an Axle)
    java.util.HashSet<ObjectSim> noCollide = new java.util.HashSet<>();

    // ---- OBJECT triggers: they belong to this object (e.self in the script) and go
    // away with it. (STATIC triggers are made from the scene: scene.onCondition(...))
    // Each one returns the trigger, so you can still set things: .name = "...", .once = true

    // when the condition becomes true
    public Script.OnCondition onCondition(Script.Condition c, Script.Script script) {
        Script.OnCondition t = new Script.OnCondition(c, script);
        own(t);
        return t;
    }

    // when this object starts touching "other" (e.other in the script)
    public Script.OnCollision onCollision(ObjectSim other, Script.Script script) {
        Script.OnCollision t = new Script.OnCollision(this, other, script);
        own(t);
        return t;
    }

    // when this object starts touching anything with that tag (e.other in the script)
    public Script.OnCollision onCollision(String tag, Script.Script script) {
        Script.OnCollision t = new Script.OnCollision(this, tag, script);
        own(t);
        return t;
    }

    // once, "delay" seconds from now (or from when it's added to a scene)
    public Script.OnTime after(float delay, Script.Script script) {
        Script.OnTime t = new Script.OnTime(now() + delay, 0, script);
        own(t);
        return t;
    }

    // every "period" seconds from now
    public Script.OnTime every(float period, Script.Script script) {
        Script.OnTime t = new Script.OnTime(now() + period, period, script);
        own(t);
        return t;
    }

    // every step
    public Script.OnStep onStep(Script.Script script) {
        Script.OnStep t = new Script.OnStep(script);
        own(t);
        return t;
    }

    // triggers made before the object is in a scene: the scene registers them when it's added
    final ArrayList<Script.Trigger> pendingTriggers = new ArrayList<>();

    // makes the trigger belong to this object and registers it in its scene
    // (or keeps it until the object is added to one)
    void own(Script.Trigger t) {
        t.owner = this;
        if (actualScene != null) actualScene.addTrigger(t);
        else pendingTriggers.add(t);
    }

    // the scene's time, or 0 if it isn't in a scene yet
    float now() { return actualScene == null ? 0 : actualScene.time; }

    // ---- For scripts (triggers) ----
    // free label to recognize objects in a script: "fuel", "fire", "piston"...
    public String tag = "";
    // false = the canvas doesn't draw it
    public boolean visible = true;
    // false = it has no collision forces with anything (see setCollidable)
    boolean collidable = true;
    // sensor: it detects contacts (OnCollision) but doesn't push nor is pushed
    public boolean sensor = false;
    boolean removed = false;

    public ObjectSim(double posX, double posY) {
        this.CoMx = posX;
        this.CoMy = posY;
        savePrev();
    }

    public void addForce(Force f) {
        f.applyObj = this;
        if (f instanceof CcColisionForce cccForce) {
            cccForces.put(cccForce.targetCircle.Objectid, cccForce);
        } else {
            forces.add(f);
        }
        updateSum();
    }

    public void updateSum() {
        float totalX = 0.0f;
        float totalY = 0.0f;
        for (Force f : forces) { totalX += f.compX; totalY += f.compY; }
        for (Force f : cccForces.values()) { totalX += f.compX; totalY += f.compY; }
        float totalTorque = 0.0f;
        for (Force f : forces) totalTorque += f.torque;
        for (Force f : contactForces.values()) {
            totalX += f.compX;
            totalY += f.compY;
            totalTorque += f.torque;
        }
        sumTorque = totalTorque;
        double heat = 0.0;
        for (Force f : forces) heat += f.power;
        for (Force f : cccForces.values()) heat += f.power;
        for (Force f : contactForces.values()) heat += f.power;
        heatPower = heat;
        for (int i = 0; i < gCount; i++) {
            VirtualGravityForce f = virtualGForces.get(i);
            totalX += f.compX;
            totalY += f.compY;
        }
        sum.compX = totalX;
        sum.compY = totalY;
    }

    public double getX() { return CoMx; }

    public double getY() { return CoMy; }

    public float getMass() { return mass; }

    public void setFixed(boolean fixed) { isFixed = fixed; }

    public double getVX() { return speedX; }

    public double getVY() { return speedY; }

    public int getId() { return Objectid; }

    public boolean isRemoved() { return removed; }

    public boolean isCollidable() { return collidable; }

    // Turns the collisions of this object off (its collision forces are dropped,
    // and the neighbors drop theirs with it) or back on (they are rebuilt).
    // The cell is marked as changed so the neighbors rebuild their lists.
    public void setCollidable(boolean on) {
        if (collidable == on) return;
        collidable = on;
        if (!on) {
            cccForces.clear();
            contactForces.clear();
        }
        if (actualGrid != null) actualGrid.newDirty.add(new Cord(xCell, yCell));
    }

    public void setPosition(double x, double y) {
        CoMx = x;
        CoMy = y;
    }

    public void setSpeed(double vx, double vy) {
        speedX = vx;
        speedY = vy;
    }

    // the objects this one is touching in this step (from its collision forces)
    public java.util.List<ObjectSim> touching() {
        ArrayList<ObjectSim> out = new ArrayList<>();
        for (Force f : cccForces.values()) if (f.touching) out.add(f.target());
        for (Force f : contactForces.values()) if (f.touching) out.add(f.target());
        return out;
    }

    // its regular forces (weight, axles, springs...), not the collisions
    public java.util.List<Force> getForces() { return forces; }

    // only before adding the object to a scene (its weight is set in addObject)
    public void setMass(float m) {
        mass = m;
        density = m / volume;
    }

    // teleport: position and speed (call it between steps, e.g. from the IO)
    public void setState(double x, double y, double vx, double vy) {
        CoMx = x;
        CoMy = y;
        speedX = vx;
        speedY = vy;
    }

    // speed of the point (px, py) of this body in the previous state
    // (a circle doesn't rotate; Polygon adds omega x r)
    double vxAt(double px, double py) { return prevSpeedX; }

    double vyAt(double px, double py) { return prevSpeedY; }

    public void savePrev() {
        prevX = CoMx;
        prevY = CoMy;
        prevSpeedX = speedX;
        prevSpeedY = speedY;
        prevTemperature = temperature;
    }

    // outer surface (2D: perimeter), for Newton cooling
    double surface() { return 0.0; }

    // dT = dt * (heat received - Newton cooling) / (m * c)
    //   heat received: energy per time removed by damping/drag + conduction
    //   Newton cooling: coolingCoef * surface * (T - ambient)
    public void updateTemperature(float step) {
        Scene s = actualScene;
        double capacity = mass * s.specificHeat;
        double cooling = s.coolingCoef * surface() * (temperature - s.ambientTemperature);
        temperature += step * (heatPower - cooling) / capacity;
    }

    public double getTemperature() { return temperature; }

    public void setTemperature(double t) { temperature = t; }

    public void updatePosition(float step) {
        if (isFixed) return;
        CoMx += step * speedX;
        CoMy += step * speedY;
    }

    public void updateSpeed(float step) {
        if (isFixed) return;
        double dvx = step * (sum.compX / mass);
        double dvy = step * (sum.compY / mass);
        speedX += dvx;
        speedY += dvy;
    }

    // regular forces + virtual gravity (collision forces are done by updateCollisions)
    public void updateForces() {
        for (Force f : forces) f.update();
        for (int i = 0; i < gCount; i++) virtualGForces.get(i).update();
        updateSum();
    }

    // ---- Cells and collisions ----

    public Boolean checkCell() {
        return xCell == actualCell.cord.x() && yCell == actualCell.cord.y();
    }

    public void updateCellInfo() {
        xCell = (int) Math.floor(prevX / actualGrid.size);
        yCell = (int) Math.floor(prevY / actualGrid.size);
    }

    public void initializeCell() {
        updateCellInfo();
        actualGrid.initializeCell(this);
    }

    // if something changed in the neighbor cells, rebuild the neighbor list and
    // ITS OWN collision forces (it no longer touches the neighbors' forces)
    public void updateCollisions() {
        if (!collidable) return;
        if (actualGrid.isDirtyAround(xCell, yCell)) updateCCcolision();
        for (CcColisionForce f : cccForces.values()) f.update();
        if (!actualScene.polygons.isEmpty()) updatePolygonContacts();
    }

    // circle vs the polygons whose bounding box covers the 3x3 cells around it
    void updatePolygonContacts() {
        HashMap<Integer, Force> next = new HashMap<>();
        // a big circle (planet) checks the polygons by bounding box instead of by cell
        java.util.List<Polygon> near = actualScene.bigCircles.contains(this)
                ? actualScene.polygons
                : actualGrid.polygonsIn(xCell - 1, yCell - 1, xCell + 1, yCell + 1);
        for (Polygon p : near) {
            if (near == actualScene.polygons && !((Circle) this).nearBox(p.minX, p.minY, p.maxX, p.maxY)) continue;
            if ((isFixed && p.isFixed) || !p.collidable || noCollide.contains(p)) continue;
            Force f = contactForces.get(p.Objectid);
            if (f == null) f = new CPColisionForce(p, this);
            next.put(p.Objectid, f);
        }
        contactForces = next;
        for (Force f : contactForces.values()) f.update();
    }

    public void updateNeighbors() {
        neightbords.clear();
        for (int i = -1; i < 2; i++) {
            for (int k = -1; k < 2; k++) {
                Cell c = actualGrid.cells.get(new Cord(xCell + k, yCell + i));
                if (c != null) neightbords.addAll(c.objects);
            }
        }
    }

    public void updateCCcolision() {
        updateNeighbors();
        HashMap<Integer, CcColisionForce> next = new HashMap<>();
        for (ObjectSim o : neightbords) {
            if (o == this || !(o instanceof Circle) || !o.collidable || noCollide.contains(o)) continue;
            // reuse the force if the neighbor was already there
            CcColisionForce f = cccForces.get(o.Objectid);
            if (f == null) {
                f = new CcColisionForce((Circle) o, actualScene.collisionK, actualScene.cNormal, actualScene.cTangent);
                f.applyObj = this;
            }
            next.put(o.Objectid, f);
        }
        cccForces = next;
    }

    // ---- Optimized gravity (Barnes-Hut) ----

    public void updateGForces(Square u, float G) {
        gCount = 0;
        if (G == 0.0f || u == null) return;
        addTGForces(u, G);
    }

    void addTGForces(Square u, float G) {
        if (u.NE == null) {
            if (!u.sObjects.isEmpty() && u != actualSquare) addVirtualGravity(u, G);
            return;
        }
        double dx = u.CoMx - prevX;
        double dy = u.CoMy - prevY;
        double r = Math.sqrt(dx * dx + dy * dy);
        addChild(u.NE, u, r, G);
        addChild(u.NO, u, r, G);
        addChild(u.SE, u, r, G);
        addChild(u.SO, u, r, G);
    }

    void addChild(Square child, Square u, double r, float G) {
        int count = child.sObjects.size();
        if (count < 2) {
            if (count == 1 && child != actualSquare) addVirtualGravity(child, G);
        } else if ((child.size / r) < u.theta && !child.holds(this)) {
            // a node that contains this object is never a point mass: its center of
            // mass is pulled toward this object itself (that made orbits explode)
            //puntual particle
            addVirtualGravity(child, G);
        } else {
            addTGForces(child, G);
        }
    }

    void addVirtualGravity(Square s, float G) {
        if (gCount < virtualGForces.size()) {
            virtualGForces.get(gCount).set(s.CoMx, s.CoMy, G, s.mass);
        } else {
            VirtualGravityForce f = new VirtualGravityForce(s.CoMx, s.CoMy, G, s.mass);
            f.applyObj = this;
            virtualGForces.add(f);
        }
        gCount++;
    }
}

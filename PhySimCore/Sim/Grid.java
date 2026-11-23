package Sim;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;

//A grid for objects in the world
public class Grid {
    Scene actualScene;
    float size = 4.0f;
    HashMap<Cord, Cell> cells = new HashMap<>();
    Boolean garbageCollector = true;

    // cells that gained or lost objects: their neighbors rebuild their collisions
    HashSet<Cord> dirty = new HashSet<>();
    HashSet<Cord> newDirty = new HashSet<>();

    // cluster = block of clusterSize x clusterSize cells; each one goes to a thread
    int clusterSize = 2;
    ArrayList<ArrayList<ObjectSim>> clusters = new ArrayList<>();

    public Grid(Scene s) { this.actualScene = s; }

    public void addCell(Cell c) {
        c.ActualGrid = this;
        cells.put(c.cord, c);
    }

    public void initializeCell(ObjectSim o) {
        Cord c = new Cord(o.xCell, o.yCell);
        Cell cell = cells.get(c);
        if (cell == null) {
            cell = new Cell(c.x(), c.y(), this);
            addCell(cell);
        }
        cell.addObj(o);
        o.actualCell = cell;
        newDirty.add(c);
    }

    // sequential: only moves the objects that changed cell (few per step)
    public void moveObjects(Collection<ObjectSim> objects) {
        for (ObjectSim o : objects) {
            if (!o.checkCell()) moveObject2Cells(o, new Cord(o.xCell, o.yCell));
        }
        dirty = newDirty;
        newDirty = new HashSet<>();
        buildClusters();
        buildPolyCells();
    }

    // big shapes: every polygon is registered in ALL the cells under its
    // bounding box, so a circle finds it by looking only at its own 3x3 cells
    HashMap<Cord, ArrayList<Polygon>> polyCells = new HashMap<>();

    void buildPolyCells() {
        polyCells.clear();
        for (Polygon p : actualScene.polygons) {
            int x0 = (int) Math.floor(p.minX / size), x1 = (int) Math.floor(p.maxX / size);
            int y0 = (int) Math.floor(p.minY / size), y1 = (int) Math.floor(p.maxY / size);
            for (int x = x0; x <= x1; x++)
                for (int y = y0; y <= y1; y++)
                    polyCells.computeIfAbsent(new Cord(x, y), k -> new ArrayList<>()).add(p);
        }
    }

    // polygons over the cells [x0..x1] x [y0..y1], without repeats
    ArrayList<Polygon> polygonsIn(int x0, int y0, int x1, int y1) {
        ArrayList<Polygon> out = new ArrayList<>();
        if (polyCells.isEmpty()) return out;
        for (int x = x0; x <= x1; x++)
            for (int y = y0; y <= y1; y++) {
                ArrayList<Polygon> l = polyCells.get(new Cord(x, y));
                if (l == null) continue;
                for (Polygon p : l) if (!out.contains(p)) out.add(p);
            }
        return out;
    }

    // all objects (by center) in the cells [x0..x1] x [y0..y1]
    ArrayList<ObjectSim> objectsIn(int x0, int y0, int x1, int y1) {
        ArrayList<ObjectSim> out = new ArrayList<>();
        for (int x = x0; x <= x1; x++)
            for (int y = y0; y <= y1; y++) {
                Cell c = cells.get(new Cord(x, y));
                if (c != null) out.addAll(c.objects);
            }
        return out;
    }

    public void moveObject2Cells(ObjectSim o, Cord cordDestination) {
        Cell source = o.actualCell;
        Cell destination = cells.get(cordDestination);
        if (destination == null) {
            destination = new Cell(cordDestination.x(), cordDestination.y(), this);
            addCell(destination);
        }
        o.actualCell = destination;
        destination.addObj(o);
        source.rmObj(o);

        //rmv old cell if is empty
        if (source.objects.isEmpty() && garbageCollector) cells.remove(source.cord);

        newDirty.add(source.cord);
        newDirty.add(cordDestination);
    }

    // groups the objects by blocks of nearby cells
    void buildClusters() {
        HashMap<Cord, ArrayList<ObjectSim>> byCluster = new HashMap<>();
        for (Cell c : cells.values()) {
            Cord key = new Cord(Math.floorDiv(c.cord.x(), clusterSize), Math.floorDiv(c.cord.y(), clusterSize));
            byCluster.computeIfAbsent(key, k -> new ArrayList<>()).addAll(c.objects);
        }
        clusters = new ArrayList<>(byCluster.values());
    }

    // did any of the 3x3 cells around (x,y) change this step?
    boolean isDirtyAround(int x, int y) {
        if (dirty.isEmpty()) return false;
        for (int i = -1; i < 2; i++)
            for (int k = -1; k < 2; k++)
                if (dirty.contains(new Cord(x + k, y + i))) return true;
        return false;
    }
}

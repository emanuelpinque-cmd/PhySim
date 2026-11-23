package Sim;

import java.util.ArrayList;

public class Cell {
    Cord cord;
    Grid ActualGrid;
    ArrayList<ObjectSim> objects = new ArrayList<>();

    public Cell(Integer x, Integer y, Grid g) {
        this.ActualGrid = g;
        this.cord = new Cord(x, y);
    }

    public void addObj(ObjectSim o) { objects.add(o); }

    public void rmObj(ObjectSim o) { objects.remove(o); }
}

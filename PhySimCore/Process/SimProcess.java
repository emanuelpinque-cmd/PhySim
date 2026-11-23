package Process;

import Sim.ObjectSim;
import Sim.Scene;

import java.util.ArrayList;

// A task of the Scene. How the runner distributes it:
//  - parallel = false        -> run() on a single thread
//  - groups() returns groups -> one group per executor task (clusters)
//  - otherwise               -> slicing: the runner cuts the objects into chunks
// update(o) may only write to o.
public abstract class SimProcess implements Runnable {
    protected Scene s;
    public boolean parallel = true;

    public SimProcess(Scene s) { this.s = s; }

    // work on a single object
    public void update(ObjectSim o) {}

    // own groups (null = use slicing)
    public ArrayList<ArrayList<ObjectSim>> groups() { return null; }

    // sequential version: all objects on this thread
    @Override
    public void run() {
        for (ObjectSim o : s.objects.values()) update(o);
    }
}

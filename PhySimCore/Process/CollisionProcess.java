package Process;

import Sim.ObjectSim;
import Sim.Scene;

import java.util.ArrayList;

// Collisions split by cell cluster: each thread takes a block of
// nearby cells, so it works on objects that are close together in memory.
public class CollisionProcess extends SimProcess {
    public CollisionProcess(Scene s) { super(s); }

    @Override
    public void update(ObjectSim o) { o.updateCollisions(); }

    @Override
    public ArrayList<ArrayList<ObjectSim>> groups() { return s.clusters(); }
}

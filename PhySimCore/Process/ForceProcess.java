package Process;

import Sim.ObjectSim;
import Sim.Scene;

public class ForceProcess extends SimProcess {
    public ForceProcess(Scene s) { super(s); }

    @Override
    public void update(ObjectSim o) { o.updateForces(); }
}

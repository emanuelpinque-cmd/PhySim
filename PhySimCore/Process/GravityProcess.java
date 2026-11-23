package Process;

import Sim.ObjectSim;
import Sim.Scene;

public class GravityProcess extends SimProcess {
    public GravityProcess(Scene s) { super(s); }

    @Override
    public void update(ObjectSim o) { o.updateGForces(s.universe, s.G); }
}

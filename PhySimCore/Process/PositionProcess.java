package Process;

import Sim.ObjectSim;
import Sim.Scene;

public class PositionProcess extends SimProcess {
    public PositionProcess(Scene s) { super(s); }

    @Override
    public void update(ObjectSim o) { o.updatePosition(s.step); }
}

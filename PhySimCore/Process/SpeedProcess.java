package Process;

import Sim.ObjectSim;
import Sim.Scene;

public class SpeedProcess extends SimProcess {
    public SpeedProcess(Scene s) { super(s); }

    @Override
    public void update(ObjectSim o) { o.updateSpeed(s.step); }
}

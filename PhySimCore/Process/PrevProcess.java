package Process;

import Sim.ObjectSim;
import Sim.Scene;

public class PrevProcess extends SimProcess {
    public PrevProcess(Scene s) { super(s); }

    @Override
    public void update(ObjectSim o) { o.savePrev(); }
}

package Process;

import Sim.ObjectSim;
import Sim.Scene;

// Temperature from energy conservation: the heat each object received from its
// forces this step, minus Newton cooling (see ObjectSim.updateTemperature).
public class HeatProcess extends SimProcess {
    public HeatProcess(Scene s) { super(s); }

    @Override
    public void update(ObjectSim o) { o.updateTemperature(s.step); }
}

package Process;

import Sim.ObjectSim;
import Sim.Scene;

public class CellInfoProcess extends SimProcess {
    public CellInfoProcess(Scene s) { super(s); }

    @Override
    public void update(ObjectSim o) { o.updateCellInfo(); }
}

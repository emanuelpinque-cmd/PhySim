package Process;

import Sim.Scene;

// Sequential but light: only moves in the grid the objects that changed
// cell (CellInfoProcess already computed the new cell in parallel).
public class CellProcess extends SimProcess {
    public CellProcess(Scene s) {
        super(s);
        parallel = false;
    }

    @Override
    public void run() { s.updateCellS(); }
}

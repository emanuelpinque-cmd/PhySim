package Process;

import Sim.Scene;

// Sequential: builds the Barnes-Hut quadtree from the previous positions.
public class TreeProcess extends SimProcess {
    public TreeProcess(Scene s) {
        super(s);
        parallel = false;
    }

    @Override
    public void run() { s.initSquare(); }
}

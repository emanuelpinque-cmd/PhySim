package Runner;

import Process.SimProcess;
import Sim.Scene;

// The only one that modifies the Scene: each step it walks its tasks and runs them.
public class MainRunner implements Runnable {
    Scene s;
    int delay;

    public MainRunner(Scene s, int delay) {
        this.s = s;
        this.delay = delay;
        s.mainRunner = this;
    }

    // one step, all on this thread
    public void step() {
        for (SimProcess task : s.tasks) task.run();
        s.time += s.step;
    }

    @Override
    public void run() {
        while (true) {
            if (!s.isRunning) return;
            step();
            try {
                Thread.sleep(delay);
            } catch (InterruptedException e) {}
        }
    }
}

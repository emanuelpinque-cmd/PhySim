package Runner;

import Sim.Scene;

// Like MainRunner, but keeps the simulation in step with the clock:
// each real second it advances scene.timeWarp simulated seconds
// (timeWarp = 1 real time, 100 = a hundred times faster).
// If the computer can't keep up, it drops the extra time instead of
// falling further and further behind; realWarp says how fast it really goes.
public class RealTimeRunner extends MainRunner {
    public volatile double realWarp = 1.0;

    public RealTimeRunner(Scene s) { super(s, 0); }

    @Override
    public void run() {
        long last = System.nanoTime();
        double owed = 0;                  // simulated time we still have to do
        double doneWindow = 0, realWindow = 0;
        while (s.isRunning) {
            long now = System.nanoTime();
            double real = (now - last) / 1e9;
            last = now;
            owed += real * s.timeWarp;
            long budgetEnd = now + 12_000_000L;   // at most ~12 ms of work per round
            double done = 0;
            while (owed >= s.step && System.nanoTime() < budgetEnd) {
                step();
                owed -= s.step;
                done += s.step;
            }
            owed = Math.min(owed, s.step * 4);    // can't keep up: forget the rest
            doneWindow += done;
            realWindow += real;
            if (realWindow > 0.5) {
                realWarp = doneWindow / realWindow;
                doneWindow = realWindow = 0;
            }
            try {
                Thread.sleep(1);
            } catch (InterruptedException e) {
                return;
            }
        }
    }
}

package Runner;

// The contract of a graphics engine for PhySim. PhySim doesn't draw and doesn't know
// how anyone draws: a graphics engine is a CanvasRunner that runs on its OWN thread,
// in parallel with the simulation runner, and only READS the scene (the public state
// of each object: position, angle, shape, color, temperature, visible...). It never
// modifies it, so it needs no locks and doesn't slow the physics down.
//
// The default one is PhySimCanvas (Java/Swing, module PhySimCanvas). Another one, in
// another language or online, can read the same state through IO (SimIO snapshots).
//
//   new PhySimCanvas(scene, 16).start();     // a window, ~60 frames per second
//   new Thread(new RealTimeRunner(scene)).start();
public abstract class CanvasRunner implements Runnable {
    public int delay;                       // ms between frames
    protected volatile boolean running = true;

    protected CanvasRunner(int delay) { this.delay = delay; }

    // once, on its thread, before the first frame (a window, a context...)
    protected void open() {}

    // one frame: read the scene and show it
    protected abstract void frame();

    public void stop() { running = false; }

    // starts it on its own thread
    public Thread start() {
        Thread t = new Thread(this, getClass().getSimpleName());
        t.start();
        return t;
    }

    @Override
    public void run() {
        open();
        while (running) {
            frame();
            try {
                Thread.sleep(delay);
            } catch (InterruptedException e) {
                return;
            }
        }
    }
}

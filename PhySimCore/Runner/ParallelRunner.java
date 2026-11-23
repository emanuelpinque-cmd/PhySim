package Runner;

import Process.SimProcess;
import Sim.ObjectSim;
import Sim.Scene;

import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

// Like MainRunner, but "parallel" tasks are spread over the executor:
// by the groups the task gives (clusters) or by cutting into chunks of "chunk".
// Between tasks it waits for all of them to finish (barrier), so the order
// of the phases is kept.
public class ParallelRunner extends MainRunner {
    ExecutorService pool;
    int chunk;
    ObjectSim[] objs;
    int objsVersion = -1;

    public ParallelRunner(Scene s, int delay, ExecutorService pool, int chunk) {
        super(s, delay);
        this.pool = pool;
        this.chunk = chunk;
    }

    // fixed pool with one thread per logical core; chunk = objects / (threads * 4)
    public ParallelRunner(Scene s, int delay) {
        this(s, delay, Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors()), 0);
    }

    @Override
    public void step() {
        // objects in an array so they can be cut by index
        if (objs == null || objsVersion != s.version) {
            objs = s.objects.values().toArray(new ObjectSim[0]);
            objsVersion = s.version;
        }
        for (SimProcess task : s.tasks) {
            if (!task.parallel) {
                task.run();
            } else if (task.groups() != null) {
                runGroups(task);
            } else {
                runSlices(task);
            }
        }
        s.time += s.step;
    }

    // one group (cluster) per executor task
    void runGroups(SimProcess task) {
        ArrayList<Future<?>> parts = new ArrayList<>();
        for (ArrayList<ObjectSim> group : task.groups()) {
            parts.add(pool.submit(() -> {
                for (ObjectSim o : group) task.update(o);
            }));
        }
        waitAll(parts);
    }

    // slicing: chunks of "size" consecutive objects
    void runSlices(SimProcess task) {
        int size = chunk > 0 ? chunk
                : Math.max(1, objs.length / (Runtime.getRuntime().availableProcessors() * 4));
        ArrayList<Future<?>> parts = new ArrayList<>();
        for (int i = 0; i < objs.length; i += size) {
            int from = i;
            int to = Math.min(i + size, objs.length);
            parts.add(pool.submit(() -> {
                for (int k = from; k < to; k++) task.update(objs[k]);
            }));
        }
        waitAll(parts);
    }

    void waitAll(ArrayList<Future<?>> parts) {
        try {
            for (Future<?> p : parts) p.get();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public void shutdown() { pool.shutdown(); }
}

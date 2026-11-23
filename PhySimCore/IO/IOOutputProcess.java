package IO;

import Process.SimProcess;

// Last task of every step: publishes a Snapshot (at most publishHz times per real second).
public class IOOutputProcess extends SimProcess {
    final SimIO io;

    public IOOutputProcess(SimIO io) {
        super(io.s);
        this.io = io;
        parallel = false;
    }

    @Override
    public void run() { io.publish(false); }
}

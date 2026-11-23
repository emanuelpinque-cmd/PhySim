package IO;

import Process.SimProcess;

// First task of every step: applies the commands queued by the outside world.
public class IOInputProcess extends SimProcess {
    final SimIO io;

    public IOInputProcess(SimIO io) {
        super(io.s);
        this.io = io;
        parallel = false;
    }

    @Override
    public void run() { io.applyCommands(); }
}

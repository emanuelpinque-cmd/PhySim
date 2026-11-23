package Process;

import Script.Contacts;
import Script.Trigger;
import Sim.Scene;

import java.util.ArrayList;

// Last physics task of every step, on a single thread: checks the triggers and
// runs their scripts. Scripts can change the scene freely here (nothing else
// of the step is running). A script that throws an error is turned off and
// the error is printed, the simulation goes on.
public class TriggerProcess extends SimProcess {
    public TriggerProcess(Scene s) {
        super(s);
        parallel = false;
    }

    @Override
    public void run() {
        if (s.triggers.isEmpty()) return;
        Contacts contacts = new Contacts(s);
        // a copy: the scripts may add new triggers (they start next step)
        for (Trigger t : new ArrayList<>(s.triggers)) {
            if (t.isRemoved() || !t.enabled) continue;
            try {
                t.check(s, contacts);
            } catch (RuntimeException e) {
                System.err.println("trigger \"" + t.name + "\" failed, it is turned off:");
                e.printStackTrace();
                t.enabled = false;
            }
        }
        s.triggers.removeIf(Trigger::isRemoved);
    }
}

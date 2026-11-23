package Script;

import Sim.Scene;

// Fires at the end of every step (e.g. to drive something by hand, like a cam).
public class OnStep extends Trigger {
    public OnStep(Script script) { this.script = script; }

    @Override
    public void check(Scene s, Contacts contacts) { fire(s, null); }
}

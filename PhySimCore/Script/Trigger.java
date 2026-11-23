package Script;

import Sim.ObjectSim;
import Sim.Scene;

// A script that runs when something happens. The triggers are checked by
// TriggerProcess at the end of every step, on a single thread, after all the
// physics: so a script can do anything to the scene (add or remove objects,
// change forces, make something invisible...) without races.
public abstract class Trigger {
    // owner object: when it's removed from the scene, its triggers go with it
    public ObjectSim self;
    public Script script;
    public boolean enabled = true;
    // fire only once, then it's removed
    public boolean once = false;
    public String name = "";
    boolean removed = false;
    public int fired = 0;

    // looks at the scene and calls fire() if it has to
    public abstract void check(Scene s, Contacts contacts);

    protected void fire(Scene s, ObjectSim other) { fire(s, self, other); }

    protected void fire(Scene s, ObjectSim self, ObjectSim other) {
        fired++;
        if (once) removed = true;
        script.run(new Event(s, this, self, other));
    }

    public void remove() { removed = true; }

    public boolean isRemoved() { return removed || (self != null && self.isRemoved()); }
}

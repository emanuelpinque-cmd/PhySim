package Script;

import Sim.ObjectSim;
import Sim.Scene;

// A script that runs when something happens. The triggers are checked by
// TriggerProcess at the end of every step, on a single thread, after all the
// physics: so a script can do anything to the scene (add or remove objects,
// change forces, make something invisible...) without races.
//
// Two kinds, so it's always clear who a script belongs to:
//   OBJECT trigger: made from an object (ball.onCollision("wall", ...)). It belongs to
//     it: in the script e.self is that object; it goes away when the object does.
//   STATIC trigger: made from the scene (scene.onCollision("fire", "fuel", ...)). It
//     belongs to nobody: e.self is null; a collision gives its two sides in e.a, e.b.
public abstract class Trigger {
    // the object it belongs to; null = a static trigger (of the scene)
    public ObjectSim owner;
    public Script script;
    public boolean enabled = true;
    // fire only once, then it's removed
    public boolean once = false;
    public String name = "";
    boolean removed = false;
    public int fired = 0;

    public boolean isStatic() { return owner == null; }

    // looks at the scene and calls fire() if it has to
    public abstract void check(Scene s, Contacts contacts);

    protected void fire(Scene s) { fire(s, null, null); }

    // a, b: the two sides of a collision (null for other triggers)
    protected void fire(Scene s, ObjectSim a, ObjectSim b) {
        fired++;
        if (once) removed = true;
        script.run(new Event(s, this, a, b));
    }

    public void remove() { removed = true; }

    public boolean isRemoved() { return removed || (owner != null && owner.isRemoved()); }
}

package Script;

import Sim.ObjectSim;
import Sim.Scene;

import java.util.HashSet;

// Fires when two objects START touching (once per contact, not every step).
// Each side can be a specific object or a tag (any object with that tag):
//   flame.onCollision("fuel", ...)            OBJECT: the flame with anything "fuel"
//                                             (e.self = flame, e.other = the fuel)
//   scene.onCollision("fire", "fuel", ...)    STATIC: anything "fire" with anything "fuel"
//   scene.onCollision(ball, goal, ...)        STATIC: these two objects
//                                             (e.a = A side, e.b = B side)
public class OnCollision extends Trigger {
    public ObjectSim a, b;
    public String tagA, tagB;
    // pairs touching the step before (so it fires only at the start of the contact)
    HashSet<Long> before = new HashSet<>();

    public OnCollision(ObjectSim a, ObjectSim b, Script script) {
        this.a = a;
        this.b = b;
        this.script = script;
    }

    public OnCollision(ObjectSim a, String tagB, Script script) {
        this.a = a;
        this.tagB = tagB;
        this.script = script;
    }

    public OnCollision(String tagA, String tagB, Script script) {
        this.tagA = tagA;
        this.tagB = tagB;
        this.script = script;
    }

    boolean isA(ObjectSim o) { return a != null ? o == a : tagA.equals(o.tag); }

    boolean isB(ObjectSim o) { return b != null ? o == b : tagB.equals(o.tag); }

    @Override
    public void check(Scene s, Contacts contacts) {
        HashSet<Long> now = new HashSet<>();
        for (ObjectSim[] pair : contacts.pairs()) {
            for (int k = 0; k < 2; k++) {
                ObjectSim x = pair[k], y = pair[1 - k];
                if (!isA(x) || !isB(y)) continue;
                long key = ((long) x.getId() << 32) | (y.getId() & 0xffffffffL);
                now.add(key);
                // the script may have removed one of them already (e.g. an explosion)
                if (!before.contains(key) && !x.isRemoved() && !y.isRemoved()) fire(s, x, y);
                if (removed) return;
            }
        }
        before = now;
    }
}

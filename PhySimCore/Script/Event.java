package Script;

import Sim.ObjectSim;
import Sim.Scene;

// What a script receives when its trigger fires.
public class Event {
    public final Scene scene;
    public final Trigger trigger;
    public final float time;
    // OBJECT trigger: the object it belongs to. STATIC trigger: null
    public final ObjectSim self;
    // OBJECT trigger, collision: the object it touched. Otherwise null
    public final ObjectSim other;
    // collision: its two sides, A and B as the trigger was written (any kind)
    public final ObjectSim a, b;

    public Event(Scene scene, Trigger trigger, ObjectSim a, ObjectSim b) {
        this.scene = scene;
        this.trigger = trigger;
        this.time = scene.time;
        this.self = trigger.owner;
        this.a = a;
        this.b = b;
        this.other = trigger.owner == null ? null : (a == trigger.owner ? b : a);
    }
}

package Script;

import Sim.ObjectSim;
import Sim.Scene;

// What a script receives when its trigger fires.
public class Event {
    public final Scene scene;
    public final Trigger trigger;
    // the object the trigger belongs to (null = it belongs to the scene)
    public final ObjectSim self;
    // the other object (OnCollision), otherwise null
    public final ObjectSim other;
    public final float time;

    public Event(Scene scene, Trigger trigger, ObjectSim self, ObjectSim other) {
        this.scene = scene;
        this.trigger = trigger;
        this.self = self;
        this.other = other;
        this.time = scene.time;
    }
}

package Script;

import Sim.ObjectSim;
import Sim.Scene;

import java.util.ArrayList;
import java.util.HashSet;

// Every pair of objects touching in this step, read from the collision forces
// (built only if some trigger needs it, once per step).
public class Contacts {
    final Scene s;
    ArrayList<ObjectSim[]> pairs;

    public Contacts(Scene s) { this.s = s; }

    public ArrayList<ObjectSim[]> pairs() {
        if (pairs != null) return pairs;
        pairs = new ArrayList<>();
        HashSet<Long> seen = new HashSet<>();
        for (ObjectSim o : s.objects.values()) {
            for (ObjectSim t : o.touching()) {
                int lo = Math.min(o.getId(), t.getId()), hi = Math.max(o.getId(), t.getId());
                if (seen.add(((long) lo << 32) | hi)) pairs.add(new ObjectSim[]{o, t});
            }
        }
        return pairs;
    }
}

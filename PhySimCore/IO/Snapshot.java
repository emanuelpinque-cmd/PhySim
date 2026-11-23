package IO;

import java.util.Map;

// A consistent picture of the whole simulation at the end of one step.
// time: simulated time; timeWarp: requested; realWarp: what the computer achieves.
public record Snapshot(double time, float G, float timeWarp, double realWarp, float step,
                       Map<Integer, BodyState> bodies) {
    public BodyState get(int handle) { return bodies.get(handle); }
}

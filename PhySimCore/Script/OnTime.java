package Script;

import Sim.Scene;

// Fires when the simulated time reaches "at". With period > 0 it repeats
// every "period" seconds after that.
public class OnTime extends Trigger {
    public float at;
    public float period;

    public OnTime(float at, float period, Script script) {
        this.at = at;
        this.period = period;
        this.script = script;
    }

    @Override
    public void check(Scene s, Contacts contacts) {
        if (s.time < at) return;
        if (period > 0) {
            at += period;
            if (at < s.time) at = s.time + period;   // too far behind: don't fire many times
        } else {
            removed = true;
        }
        fire(s, null);
    }
}

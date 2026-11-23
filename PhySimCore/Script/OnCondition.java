package Script;

import Sim.Scene;

// The most universal one: fires when the condition becomes true (it was
// false the step before). With everyStep = true it fires on every step
// while the condition holds.
public class OnCondition extends Trigger {
    public Condition condition;
    public boolean everyStep = false;
    boolean was = false;

    public OnCondition(Condition condition, Script script) {
        this.condition = condition;
        this.script = script;
    }

    @Override
    public void check(Scene s, Contacts contacts) {
        boolean now = condition.test();
        if (now && (everyStep || !was)) fire(s, null);
        was = now;
    }
}

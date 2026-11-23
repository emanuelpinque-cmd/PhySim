package Script;

// A condition on any attribute of the simulation:  () -> piston.getY() < 3
public interface Condition {
    boolean test();
}

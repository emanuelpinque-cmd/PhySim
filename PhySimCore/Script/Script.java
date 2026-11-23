package Script;

// The code of a trigger: what happens when it fires. It's plain Java, written
// as a lambda:  e -> e.scene.remove(e.other)
// "e" says who fired it (see Event).
public interface Script {
    void run(Event e);
}

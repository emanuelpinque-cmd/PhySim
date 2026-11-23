package Audio;

// A short mechanical click: a burst of noise and a low knock, ~25 ms.
public class Click extends Voice {
    double t = 0;

    public Click() { volume = 0.5f; }

    @Override
    protected double next() {
        t += 1.0 / Sound.RATE;
        double env = Math.exp(-t / 0.004);
        return env * (0.6 * noise() + 0.6 * Math.sin(2 * Math.PI * 180 * t));
    }

    @Override
    protected boolean finished() { return t > 0.03; }
}

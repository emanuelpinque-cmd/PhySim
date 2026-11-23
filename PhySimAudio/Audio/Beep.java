package Audio;

// A short sine tone with a soft start and end.
public class Beep extends Voice {
    final double freq, length;
    double t = 0;

    public Beep(double freq, double seconds) {
        this.freq = freq;
        this.length = seconds;
        volume = 0.3f;
    }

    @Override
    protected double next() {
        t += 1.0 / Sound.RATE;
        double env = Math.min(1, Math.min(t / 0.01, (length - t) / 0.02));
        return Math.max(0, env) * Math.sin(2 * Math.PI * freq * t);
    }

    @Override
    protected boolean finished() { return t >= length; }
}

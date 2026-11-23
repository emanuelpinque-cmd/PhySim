package Audio;

// Something that sounds: it gives one sample at a time (-1..1) at Sound.RATE.
// Its parameters can be changed by a script while it plays (they are volatile).
// stop() fades it out in a few ms (no click), then it's done.
public abstract class Voice {
    public volatile float volume = 1.0f;
    volatile boolean stopping = false;
    double fade = 1.0;
    boolean playing = false;

    // the next sample, without volume or fade (Sound applies them)
    protected abstract double next();

    // a sound that ends by itself (a beep, a click) returns true when it's over
    protected boolean finished() { return false; }

    double sample() {
        if (stopping) fade -= 1.0 / (0.03 * Sound.RATE);   // 30 ms fade out
        else if (fade < 1) fade = Math.min(1, fade + 1.0 / (0.01 * Sound.RATE));
        return next() * volume * Math.max(0, fade);
    }

    boolean done() { return finished() || (stopping && fade <= 0); }

    public boolean isPlaying() { return playing; }

    protected static double noise() { return Math.random() * 2 - 1; }
}

package Audio;

// A single-cylinder 4-stroke engine: one exhaust pop every two turns (rpm / 120 per
// second). Each pop is a short burst of low resonance and noise that dies out; at
// idle you hear the separate "put-put", revving up they join into a buzz that goes
// up in pitch. Plus a faint mechanical whine of the valvetrain.
// Parameters (set them from a script): rpm, load (0..1, the throttle: louder, rougher).
public class EngineVoice extends Voice {
    public volatile double rpm = 1400;
    public volatile double load = 0;

    double r = 1400, l = 0;          // smoothed
    double phase = 0, env = 0, res = 0, mech = 0, lp = 0, lp2 = 0;

    public EngineVoice() { volume = 0.8f; }

    @Override
    protected double next() {
        r += (rpm - r) * 0.0004;     // ~60 ms
        l += (load - l) * 0.0003;
        double fire = r / 120.0;     // pops per second
        phase += fire / Sound.RATE;
        if (phase >= 1) {
            phase -= 1;
            env = 0.8 + 0.2 * Math.random();      // each pop a bit different
            res = 0;
        }
        double tau = Math.min(0.02, 0.55 / fire);
        env *= Math.exp(-1.0 / (tau * Sound.RATE));
        double fr = 65 + 2.2 * fire + 40 * l;   // exhaust resonance, up with rpm and load
        res += fr / Sound.RATE;
        lp += 0.12 * (noise() - lp);
        lp2 += 0.03 * (lp - lp2);
        double pop = env * (0.7 * Math.sin(2 * Math.PI * res) + (0.45 + 0.4 * l) * lp + 0.5 * lp2);
        mech += (r / 60.0 * 4) / Sound.RATE;
        double whine = 0.03 * (2 * (mech - Math.floor(mech)) - 1);
        return (0.65 + 0.35 * l) * pop + whine;
    }
}

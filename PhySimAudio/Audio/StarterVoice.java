package Audio;

// An electric starter cranking a small engine (a 110 cc bike): the whine of the
// motor and its gears, slowing down at every compression of the engine
// ("rrr-rrr-rrr"). voltage 0..1 (the battery): weaker = slower and lower.
public class StarterVoice extends Voice {
    public volatile double voltage = 1;

    double v = 1, t = 0, ph = 0, ph2 = 0, lp = 0;

    public StarterVoice() { volume = 0.45f; }

    @Override
    protected double next() {
        t += 1.0 / Sound.RATE;
        v += (voltage - v) * 0.001;
        double crank = 2.5 + 4.5 * v;                         // compressions per second
        double c = Math.pow(Math.abs(Math.sin(Math.PI * crank * t)), 6);   // a compression
        double f = (120 + 200 * v) * (1 - 0.18 * c);         // the motor slows on it
        ph += f / Sound.RATE;
        ph2 += 2.03 * f / Sound.RATE;
        double saw = 2 * (ph - Math.floor(ph)) - 1;
        double gear = Math.sin(2 * Math.PI * ph2);
        lp += 0.2 * (noise() - lp);
        double amp = 0.55 + 0.45 * c;                         // louder when it strains
        return amp * (0.55 * saw + 0.3 * gear + 0.25 * lp);
    }
}

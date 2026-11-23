package Game;

import java.awt.Color;

// Game-side colors for a temperature (the engine's own canvas has Sim.Thermal;
// the game keeps its own so it only depends on the IO). Roughly a glowing body:
// own color until ~700 K, then dark red, orange, yellow and white.
public class HeatColor {
    static final double START = 700;

    public static Color color(Color base, double t) {
        if (!(t > START)) return base;
        if (t < 1100) return SpaceGame.mix(base, new Color(190, 35, 10), (float) ((t - START) / 400));
        if (t < 1600) return SpaceGame.mix(new Color(190, 35, 10), new Color(255, 120, 30), (float) ((t - 1100) / 500));
        if (t < 2400) return SpaceGame.mix(new Color(255, 120, 30), new Color(255, 220, 120), (float) ((t - 1600) / 800));
        return SpaceGame.mix(new Color(255, 220, 120), new Color(255, 250, 235), (float) ((t - 2400) / 1100));
    }

    // 0 (not glowing) .. 1 (white hot)
    public static float glow(double t) {
        return (float) Math.max(0, Math.min(1, (t - START) / 1800));
    }
}

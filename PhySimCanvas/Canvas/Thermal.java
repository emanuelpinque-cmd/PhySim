package Canvas;

import java.awt.Color;

// How PhySimCanvas shows temperature, roughly like a glowing (black) body:
// its own color until ~700, then dark red, orange, yellow and white.
// (PhySim only gives the temperature; this is a choice of this graphics engine.)
public class Thermal {
    public static final double GLOW_START = 700;

    public static Color color(Color base, double t) {
        if (!(t > GLOW_START)) return base;
        if (t < 1100) return mix(base, new Color(190, 35, 10), (float) ((t - GLOW_START) / 400));
        if (t < 1600) return mix(new Color(190, 35, 10), new Color(255, 120, 30), (float) ((t - 1100) / 500));
        if (t < 2400) return mix(new Color(255, 120, 30), new Color(255, 220, 120), (float) ((t - 1600) / 800));
        return mix(new Color(255, 220, 120), new Color(255, 250, 235), (float) ((t - 2400) / 1100));
    }

    // 0 (not glowing) .. 1 (white hot), for halos and trails
    public static float glow(double t) {
        return (float) Math.max(0, Math.min(1, (t - GLOW_START) / 1800));
    }

    static Color mix(Color a, Color b, float t) {
        t = Math.max(0, Math.min(1, t));
        return new Color((int) (a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }
}

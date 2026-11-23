package Sim;

// Colors are just data for PhySim: an int 0xAARRGGBB (like java.awt.Color.getRGB()).
// The engine never draws; each graphics engine reads the color and decides.
public final class Rgb {
    private Rgb() {}

    public static int of(int r, int g, int b) { return 0xFF000000 | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b); }

    public static int r(int c) { return (c >> 16) & 255; }

    public static int g(int c) { return (c >> 8) & 255; }

    public static int b(int c) { return c & 255; }

    // from a to b, t in 0..1
    public static int mix(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        return of((int) (r(a) + (r(b) - r(a)) * t), (int) (g(a) + (g(b) - g(a)) * t), (int) (b(a) + (b(b) - b(a)) * t));
    }

    static int clamp(int v) { return Math.max(0, Math.min(255, v)); }
}

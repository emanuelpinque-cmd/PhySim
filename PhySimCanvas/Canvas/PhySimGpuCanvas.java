package Canvas;

import Runner.CanvasRunner;
import Sim.GpuScene;

import javax.swing.JFrame;
import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.stream.IntStream;

// PhySim's default graphics engine for GpuScene, a CanvasRunner like PhySimCanvas
// (its own thread, it only reads). Like PhySimCanvas (camera that follows the main body,
// trails, heat glow, wheel zoom), but painting pixels
// directly because there are hundreds of thousands of particles.
public class PhySimGpuCanvas extends CanvasRunner {
    GpuScene s;
    public float scale = 1.0f;           // pixels per unit
    public float followRadius = 600.0f;
    public float trail = 0.80f;          // how much of the previous frame remains
    public float glowTrail = 0.75f;
    public int background = 0x06070E;
    public String title = "";
    float camX, camY;
    boolean camReady = false;
    public BufferedImage frame;
    float[] base, glow;
    int w, h;

    public PhySimGpuCanvas(GpuScene s, int delay) {
        super(delay);
        this.s = s;
    }

    // center of mass of whatever is near the camera (the main body)
    void follow(GpuScene.Frame f) {
        boolean all = !camReady;
        float r2 = followRadius * followRadius;
        double x = 0, y = 0, m = 0;
        for (int i = 0; i < s.n; i++) {
            float dx = f.x()[i] - camX, dy = f.y()[i] - camY;
            if (!all && dx * dx + dy * dy > r2) continue;
            x += f.x()[i] * s.mass[i];
            y += f.y()[i] * s.mass[i];
            m += s.mass[i];
        }
        if (m == 0) return;
        if (!camReady) {
            camX = (float) (x / m);
            camY = (float) (y / m);
            camReady = true;
        }
        camX += ((float) (x / m) - camX) * 0.05f;
        camY += ((float) (y / m) - camY) * 0.05f;
    }

    // color by temperature, same scale as Canvas.Thermal (own color until 700,
    // then dark red, orange, yellow, white), without allocating a Color per particle
    static final float[][] STOPS = {{700, 0, 0, 0}, {1100, 0.75f, 0.14f, 0.04f}, {1600, 1.0f, 0.47f, 0.12f},
            {2400, 1.0f, 0.86f, 0.47f}, {3500, 1.0f, 0.98f, 0.92f}};

    // Heat-only colors (colorByHeat): every particle is painted by its temperature
    // alone, so the planets' own colors don't pass for heat. Cold rock is dark
    // gray, then dark red, orange, yellow, white, and blue-white above 5000 K.
    public boolean colorByHeat = false;
    // additive: every particle ADDS its light (stars, galaxies); a black particle
    // (color 0, e.g. dark matter) is invisible. brightness = light of one particle
    public boolean additive = false;
    public float brightness = 0.08f;
    static final float[][] HEAT = {{300, 0.20f, 0.21f, 0.25f}, {650, 0.30f, 0.20f, 0.20f}, {950, 0.55f, 0.10f, 0.05f},
            {1350, 0.85f, 0.25f, 0.05f}, {1900, 1.0f, 0.52f, 0.10f}, {2600, 1.0f, 0.80f, 0.35f},
            {3600, 1.0f, 0.97f, 0.85f}, {5500, 0.85f, 0.92f, 1.0f}};

    static void heatOnly(float temp, float[] out) {
        float[] lo = HEAT[0], hi = HEAT[0];
        if (temp <= HEAT[0][0]) hi = lo;
        else if (temp >= HEAT[HEAT.length - 1][0]) lo = hi = HEAT[HEAT.length - 1];
        else for (int i = 1; i < HEAT.length; i++) {
            if (temp < HEAT[i][0]) { lo = HEAT[i - 1]; hi = HEAT[i]; break; }
        }
        float t = hi == lo ? 0 : (temp - lo[0]) / (hi[0] - lo[0]);
        out[0] = lo[1] + (hi[1] - lo[1]) * t;
        out[1] = lo[2] + (hi[2] - lo[2]) * t;
        out[2] = lo[3] + (hi[3] - lo[3]) * t;
    }

    static void hot(int rgb, float temp, float[] out) {
        float r = ((rgb >> 16) & 255) / 255f, g = ((rgb >> 8) & 255) / 255f, b = (rgb & 255) / 255f;
        if (temp > STOPS[0][0]) {
            float[] from = {r, g, b};
            for (int i = 1; i < STOPS.length; i++) {
                float[] lo = STOPS[i - 1], hi = STOPS[i];
                float t = Math.min(1, (temp - lo[0]) / (hi[0] - lo[0]));
                if (i > 1) from = new float[]{lo[1], lo[2], lo[3]};
                r = from[0] + (hi[1] - from[0]) * t;
                g = from[1] + (hi[2] - from[1]) * t;
                b = from[2] + (hi[3] - from[2]) * t;
                if (temp < hi[0]) break;
            }
        }
        out[0] = r; out[1] = g; out[2] = b;
    }

    public void renderFrame(int width, int height) {
        GpuScene.Frame f = s.frame;
        if (f == null) return;
        if (frame == null || width != w || height != h) {
            w = width; h = height;
            frame = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            base = new float[w * h * 3];
            glow = new float[w * h * 3];
        }
        follow(f);
        final float tr = trail, gt = glowTrail;
        IntStream.range(0, h).parallel().forEach(row -> {
            for (int i = row * w * 3, e = i + w * 3; i < e; i++) { base[i] *= tr; glow[i] *= gt; }
        });

        float[] c = new float[3];
        float[] fx = f.x(), fy = f.y(), fh = f.heat();
        for (int i = 0; i < s.n; i++) {
            float sx = (fx[i] - camX) * scale + w * 0.5f;
            float sy = h * 0.5f - (fy[i] - camY) * scale;
            float rp = s.radius[i] * scale;
            if (sx < -8 || sy < -8 || sx >= w + 8 || sy >= h + 8) continue;
            float temp = s.ambientTemperature + fh[i];
            if (additive) {
                int rgb = s.color[i];
                if (rgb == 0 || (rgb & 0xFFFFFF) == 0) continue;
                int px = (int) sx, py = (int) sy;
                if (px < 0 || py < 0 || px >= w || py >= h) continue;
                int k = (py * w + px) * 3;
                glow[k] += ((rgb >> 16) & 255) / 255f * brightness;
                glow[k + 1] += ((rgb >> 8) & 255) / 255f * brightness;
                glow[k + 2] += (rgb & 255) / 255f * brightness;
                continue;
            }
            if (colorByHeat) heatOnly(temp, c);
            else hot(s.color[i], temp, c);
            if (rp < 0.8f) {
                // particle smaller than a pixel
                int px = (int) sx, py = (int) sy;
                if (px < 0 || py < 0 || px >= w || py >= h) continue;
                int k = (py * w + px) * 3;
                base[k] = Math.max(base[k], c[0]); base[k + 1] = Math.max(base[k + 1], c[1]); base[k + 2] = Math.max(base[k + 2], c[2]);
            } else {
                // a bit bigger to cover the gaps between particles
                float rd = rp + 0.5f;
                int r = (int) Math.ceil(rd);
                float rr = rd * rd;
                for (int dy = -r; dy <= r; dy++) {
                    int py = (int) sy + dy;
                    if (py < 0 || py >= h) continue;
                    for (int dx = -r; dx <= r; dx++) {
                        int px = (int) sx + dx;
                        if (px < 0 || px >= w || dx * dx + dy * dy > rr) continue;
                        int k = (py * w + px) * 3;
                        base[k] = Math.max(base[k], c[0]); base[k + 1] = Math.max(base[k + 1], c[1]); base[k + 2] = Math.max(base[k + 2], c[2]);
                    }
                }
            }
            // glow halo on hot particles
            // halo only above 3000 K: tens of thousands of overlapping halos
            // (a hot core) would wash everything out to white
            if (temp > 3000) {
                float a = Math.min(0.06f, 0.06f * (temp - 3000) / 1000);
                int gr = Math.max(2, (int) (rp * 3));
                for (int dy = -gr; dy <= gr; dy++) {
                    int py = (int) sy + dy;
                    if (py < 0 || py >= h) continue;
                    for (int dx = -gr; dx <= gr; dx++) {
                        int px = (int) sx + dx;
                        if (px < 0 || px >= w) continue;
                        float fall = 1.0f - (float) Math.sqrt(dx * dx + dy * dy) / (gr + 1);
                        if (fall <= 0) continue;
                        int k = (py * w + px) * 3;
                        glow[k] += c[0] * a * fall; glow[k + 1] += c[1] * a * fall; glow[k + 2] += c[2] * a * fall;
                    }
                }
            }
        }

        int[] out = ((DataBufferInt) frame.getRaster().getDataBuffer()).getData();
        int bgR = (background >> 16) & 255, bgG = (background >> 8) & 255, bgB = background & 255;
        IntStream.range(0, h).parallel().forEach(row -> {
            for (int p = row * w, e = p + w; p < e; p++) {
                int k = p * 3;
                int r = Math.min(255, bgR + (int) ((base[k] + glow[k]) * 255));
                int g = Math.min(255, bgG + (int) ((base[k + 1] + glow[k + 1]) * 255));
                int b = Math.min(255, bgB + (int) ((base[k + 2] + glow[k + 2]) * 255));
                out[p] = (r << 16) | (g << 8) | b;
            }
        });
    }

    public String hud() {
        GpuScene.Frame f = s.frame;
        String phase = s.settleSteps == 0 ? "" : !s.launched ? "asentando planetas..." : "impacto";
        return String.format("%s   t = %.1f   particulas = %,d   %.2f ms/paso   %s   (rueda: zoom)",
                title, f == null ? 0 : f.time(), s.n, s.runner == null ? 0 : s.runner.msPerStep, phase);
    }

    JPanel panel;

    @Override
    protected void open() {
        JFrame win = new JFrame("PhySimGPU");
        win.setSize(1400, 950);
        win.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        panel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                if (frame == null) return;
                g.drawImage(frame, 0, 0, null);
                g.setColor(new Color(200, 200, 210));
                g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
                g.drawString(hud(), 12, 22);
            }
        };
        panel.addMouseWheelListener(e -> scale *= (float) Math.pow(1.1, -e.getPreciseWheelRotation()));
        win.add(panel);
        win.setVisible(true);
    }

    @Override
    protected void frame() {
        if (panel.getWidth() > 0) renderFrame(panel.getWidth(), panel.getHeight());
        panel.repaint();
    }
}

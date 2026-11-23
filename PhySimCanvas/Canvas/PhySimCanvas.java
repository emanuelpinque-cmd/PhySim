package Canvas;

import Runner.CanvasRunner;
import Sim.Axle;
import Sim.ObjectSim;
import Sim.Scene;

import javax.swing.JFrame;
import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

// PhySim's default graphics engine (Java/Swing). A CanvasRunner: it runs on its own
// thread, in parallel with the simulation, and only reads the scene.
// The camera follows the center of mass (or an object); the mouse wheel zooms.
// Trails: instead of clearing each frame, the background is painted translucent.
// renderFrame(w, h) draws into "frame" without a window (headless renders, insets).
public class PhySimCanvas extends CanvasRunner {
    Scene s;
    public float scale = 3.0f;
    public Color background = new Color(6, 7, 14);
    public int trail = 70; // 255 = no trail, lower = longer trail
    double camX;
    double camY;
    boolean camReady = false;
    public BufferedImage frame;

    public PhySimCanvas(Scene s, int delay) {
        super(delay);
        this.s = s;
    }

    // follows the main body: center of mass of whatever is within
    // followRadius of the camera (what flies away doesn't drag it)
    public float followRadius = 150.0f;
    // if set, the camera follows this object instead of the center of mass
    public ObjectSim follow;

    void followCenterOfMass() {
        if (follow != null) {
            if (!camReady) {
                camX = follow.getX();
                camY = follow.getY();
                camReady = true;
            }
            camX += (follow.getX() - camX) * 0.1;
            camY += (follow.getY() - camY) * 0.1;
            return;
        }
        boolean all = !camReady;
        double r2 = followRadius * followRadius;
        double x = 0, y = 0, m = 0;
        for (ObjectSim o : s.objects.values()) {
            double dx = o.getX() - camX, dy = o.getY() - camY;
            if (!all && dx * dx + dy * dy > r2) continue;
            x += o.getX() * o.getMass();
            y += o.getY() * o.getMass();
            m += o.getMass();
        }
        if (m == 0) return;
        if (!camReady) {
            camX = x / m;
            camY = y / m;
            camReady = true;
        }
        camX += (x / m - camX) * 0.05f;
        camY += (y / m - camY) * 0.05f;
    }

    // draws one frame into "frame"
    public void renderFrame(int w, int h) {
        followCenterOfMass();
        if (frame == null || frame.getWidth() != w || frame.getHeight() != h) {
            frame = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = frame.createGraphics();
            g.setColor(background);
            g.fillRect(0, 0, w, h);
            g.dispose();
        }
        Graphics2D g = frame.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(background.getRed(), background.getGreen(), background.getBlue(), trail));
        g.fillRect(0, 0, w, h);
        cleanTrails();
        for (ObjectSim o : s.objects.values()) if (o.visible) Shapes2D.draw(g, o, camX, camY, scale, w, h);
        // axles: a small light circle where they are
        g.setColor(new Color(220, 220, 230));
        for (Axle a : s.axles) {
            if (!a.visible || !a.a.visible || !a.b.visible) continue;
            double[] p = a.position();
            int ax = (int) Math.round((p[0] - camX) * scale) + w / 2, ay = h / 2 - (int) Math.round((p[1] - camY) * scale);
            int r = Math.max(2, Math.round(0.25f * scale));
            g.fillOval(ax - r, ay - r, 2 * r, 2 * r);
        }
        g.dispose();
    }

    // the translucent fade never fully reaches the background (rounding):
    // whatever is already almost background gets cleared
    void cleanTrails() {
        int[] px = ((java.awt.image.DataBufferInt) frame.getRaster().getDataBuffer()).getData();
        int bg = background.getRGB() & 0xFFFFFF;
        int br = (bg >> 16) & 255, bgG = (bg >> 8) & 255, bb = bg & 255;
        for (int i = 0; i < px.length; i++) {
            int p = px[i];
            if (Math.abs(((p >> 16) & 255) - br) < 8 && Math.abs(((p >> 8) & 255) - bgG) < 8 && Math.abs((p & 255) - bb) < 8)
                px[i] = bg;
        }
    }

    JPanel panel;

    @Override
    protected void open() {
        JFrame sim = new JFrame("PhySim");
        sim.setSize(1200, 900);
        sim.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        panel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                if (frame == null) return;
                g.drawImage(frame, 0, 0, null);
                g.setColor(Color.LIGHT_GRAY);
                g.drawString(String.format("t = %.1f   objects = %d   (wheel: zoom)", s.time, s.objects.size()), 10, 20);
            }
        };
        panel.addMouseWheelListener(e -> scale *= (float) Math.pow(1.1, -e.getPreciseWheelRotation()));
        sim.add(panel);
        sim.setVisible(true);
    }

    @Override
    protected void frame() {
        if (panel.getWidth() > 0) renderFrame(panel.getWidth(), panel.getHeight());
        panel.repaint();
    }
}

package Canvas;

import Sim.Circle;
import Sim.ObjectSim;
import Sim.Polygon;

import java.awt.Color;
import java.awt.Graphics;

// How PhySimCanvas draws each kind of object, from its public state only
// (position, angle, shape, color, temperature). The engine knows nothing of this.
public class Shapes2D {
    // camX/camY: world point at the center of the image; scale: pixels per unit
    public static void draw(Graphics g, ObjectSim o, double camX, double camY, float scale, int w, int h) {
        if (o instanceof Circle c) circle(g, c, camX, camY, scale, w, h);
        else if (o instanceof Polygon p) polygon(g, p, camX, camY, scale, w, h);
    }

    static void circle(Graphics g, Circle c0, double camX, double camY, float scale, int w, int h) {
        int px = (int) ((c0.getX() - camX) * scale) + w / 2;
        int py = h / 2 - (int) ((c0.getY() - camY) * scale);
        int r = Math.max(1, Math.round(c0.getRadius() * scale));
        if (px < -4 * r || py < -4 * r || px > w + 4 * r || py > h + 4 * r) return;
        Color c = Thermal.color(new Color(c0.color), c0.temperature);
        // glow halo on whatever is hot
        float glow = Thermal.glow(c0.temperature);
        if (glow > 0.05f) {
            int gr = r * 3;
            int alpha = (int) (70 * glow);
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha));
            g.fillOval(px - gr, py - gr, gr * 2, gr * 2);
        }
        g.setColor(c);
        g.fillOval(px - r, py - r, r * 2, r * 2);
    }

    static void polygon(Graphics g, Polygon p, double camX, double camY, float scale, int w, int h) {
        float[] v = p.localVertices();
        int n = v.length / 2;
        int[] sx = new int[n], sy = new int[n];
        float c = (float) Math.cos(p.getAngle()), s = (float) Math.sin(p.getAngle());
        double x = p.getX(), y = p.getY();
        for (int i = 0; i < n; i++) {
            float lx = v[2 * i], ly = v[2 * i + 1];
            sx[i] = (int) Math.round((x + lx * c - ly * s - camX) * scale) + w / 2;
            sy[i] = h / 2 - (int) Math.round((y + lx * s + ly * c - camY) * scale);
        }
        Color col = Thermal.color(new Color(p.color), p.temperature);
        g.setColor(col);
        g.fillPolygon(sx, sy, n);
        g.setColor(col.darker());
        g.drawPolygon(sx, sy, n);
        if (p.showRotation) {
            int cx = (int) Math.round((x - camX) * scale) + w / 2;
            int cy = h / 2 - (int) Math.round((y - camY) * scale);
            g.drawLine(cx, cy, sx[0], sy[0]);
            g.drawLine(cx, cy, sx[n / 2], sy[n / 2]);
        }
    }
}

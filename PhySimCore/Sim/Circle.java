package Sim;

public class Circle extends ObjectSim {
    float radius;
    public int color = Rgb.of(200, 210, 230);   // data: the graphics engine decides how to use it

    public Circle(float radius, float posx, float posy) {
        super(posx, posy);
        this.radius = radius;
        this.density = 1.0f;
        this.volume = (float) (Math.PI * radius * radius);
        this.mass = volume * density;
    }

    public float getRadius() { return radius; }

    @Override
    double surface() { return 2 * Math.PI * radius; }

    // is the box [x0,x1] x [y0,y1] within one unit of this circle (previous state)?
    boolean nearBox(double x0, double y0, double x1, double y1) {
        double dx = Math.max(x0 - prevX, Math.max(0, prevX - x1));
        double dy = Math.max(y0 - prevY, Math.max(0, prevY - y1));
        double r = radius + 1.0;
        return dx * dx + dy * dy <= r * r;
    }
}

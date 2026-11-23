package IO;

// What the outside world can see of one body. "shape" holds the polygon's
// vertices relative to its center of mass at angle 0 (x0, y0, x1, y1, ...),
// or null for a circle. temperature comes from energy conservation.
public record BodyState(int handle, double x, double y, double vx, double vy,
                        float angle, float omega, float radius, float mass, float[] shape,
                        double temperature) {}

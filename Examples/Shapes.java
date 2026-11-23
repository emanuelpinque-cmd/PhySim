import Sim.Circle;
import Sim.Polygon;
import Sim.Scene;

import Sim.Rgb;
import java.util.Random;

// Polygons demo: squares, rectangles, triangles, pentagons and hexagons fall
// into a box with two ramps, together with a pile of circles.
public class Shapes {
    static final int WALL = Rgb.of(90, 96, 112);
    static final int[] PALETTE = {
            Rgb.of(90, 150, 255), Rgb.of(255, 150, 60), Rgb.of(120, 220, 150),
            Rgb.of(240, 100, 120), Rgb.of(250, 210, 90), Rgb.of(170, 130, 255)};

    public static Scene demo() {
        Scene s = new Scene();
        s.setGravity(-9.8f);        // before adding objects: the weight is set in addObject
        s.step = 0.004f;
        s.collisionK = 3000.0f;
        s.cNormal = 25.0f;
        s.cTangent = 8.0f;
        s.specificHeat = 2.0f;
        s.coolingCoef = 0.05f;

        // the box and the ramps never move
        fixed(s, Polygon.rectangle(0, -45, 176, 6, 0));
        fixed(s, Polygon.rectangle(-85, 5, 6, 106, 0));
        fixed(s, Polygon.rectangle(85, 5, 6, 106, 0));
        fixed(s, Polygon.rectangle(-42, -8, 70, 3, -14));
        fixed(s, Polygon.rectangle(45, -24, 70, 3, 12));

        Random rnd = new Random(7);
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 10; col++) {
                float x = -68 + col * 15 + (row % 2) * 6;
                float y = 18 + row * 11;
                float angle = rnd.nextFloat() * 90;
                Polygon p = switch ((row * 10 + col) % 5) {
                    case 0 -> Polygon.square(x, y, 5, angle);
                    case 1 -> Polygon.rectangle(x, y, 8, 3, angle);
                    case 2 -> Polygon.regular(x, y, 3.2f, 3, angle);   // triangle
                    case 3 -> Polygon.regular(x, y, 3.0f, 6, angle);   // hexagon
                    default -> Polygon.regular(x, y, 3.0f, 5, angle);  // pentagon
                };
                p.color = PALETTE[(row * 10 + col) % PALETTE.length];
                s.addObject(p);
            }
        }
        // a pile of circles on top
        for (int i = 0; i < 24; i++) {
            for (int j = 0; j < 6; j++) {
                Circle c = new Circle(1.0f, -35 + i * 2.6f + (j % 2) * 1.3f, 68 + j * 2.4f);
                c.color = Rgb.of(200, 210, 230);
                s.addObject(c);
            }
        }
        return s;
    }

    static void fixed(Scene s, Polygon p) {
        p.setFixed(true);
        p.color = WALL;
        s.addObject(p);
    }
}

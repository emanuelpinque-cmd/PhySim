package Sim;

import java.util.ArrayList;

//GravityOptimizationLogic (Barnes-Hut). Built from the previous positions.
public class Square {
    Square NE;
    Square NO;
    Square SE;
    Square SO;
    Square dad;
    double x;
    double y;
    double CoMx;
    double CoMy;
    double mass;
    double size;
    int deep;
    ArrayList<ObjectSim> sObjects;
    double theta = 0.256f;
    int cut = 100;

    //Universe constructor
    public Square(Scene s, double size) {
        this.size = size;
        this.deep = 0;
        sObjects = new ArrayList<>(s.objects.values());
        getCoMs();
        double center = size / 2;
        NE = new Square(this, center, center);
        NO = new Square(this, -center, center);
        SE = new Square(this, center, -center);
        SO = new Square(this, -center, -center);
    }

    private Square(Square dad, double x, double y) {
        this.x = x;
        this.y = y;
        this.dad = dad;
        this.deep = dad.deep + 1;
        this.size = dad.size / 2;
        sObjects = new ArrayList<>();
        updateObjects();

        if (sObjects.size() < 2 || deep > cut) {
            for (ObjectSim o : sObjects) o.actualSquare = this;
            return;
        }
        double center = size / 2;
        NE = new Square(this, x + center, y + center);
        NO = new Square(this, x - center, y + center);
        SE = new Square(this, x + center, y - center);
        SO = new Square(this, x - center, y - center);
    }

    // is o inside this node (previous position)?
    boolean holds(ObjectSim o) {
        return x - size <= o.prevX && o.prevX < x + size && y - size <= o.prevY && o.prevY < y + size;
    }

    private void updateObjects() {
        //filter objects
        for (ObjectSim o : dad.sObjects) {
            if (x - size <= o.prevX && o.prevX < x + size && y - size <= o.prevY && o.prevY < y + size)
                sObjects.add(o);
        }
        getCoMs();
    }

    private void getCoMs() {
        if (sObjects.isEmpty()) return;
        double sumX = 0.0f;
        double sumY = 0.0f;
        mass = 0.0f;
        for (ObjectSim o : sObjects) {
            mass += o.mass;
            sumX += o.prevX * o.mass;
            sumY += o.prevY * o.mass;
        }
        CoMx = sumX / mass;
        CoMy = sumY / mass;
    }
}

package Sim;

public class CcColisionForce extends Force {
    Circle targetCircle;
    float cNormal;
    float cTangent;
    float k;

    public CcColisionForce(Circle targetCircle, float k, float cNormal, float cTangent) {
        this.targetCircle = targetCircle;
        this.k = k;
        this.cNormal = cNormal;
        this.cTangent = cTangent;
    }

    @Override
    ObjectSim target() { return targetCircle; }

    @Override
    public void update() {
        Circle applyCircle = (Circle) this.applyObj;

        double dx = applyCircle.prevX - targetCircle.prevX;
        double dy = applyCircle.prevY - targetCircle.prevY;
        double r = Math.sqrt(dx * dx + dy * dy);
        double rsum = applyCircle.radius + targetCircle.radius;

        if (rsum < r || r == 0) {
            touching = false;
            compX = 0.0f;
            compY = 0.0f;
            power = 0.0f;
            return;
        }

        touching = true;
        if (sensorContact()) return;
        double magnitud = k * (rsum - r);
        //normal vector
        double nx = dx / r;
        double ny = dy / r;
        //tangent vector
        double tx = -ny;
        double ty = nx;

        double relVelX = applyCircle.prevSpeedX - targetCircle.prevSpeedX;
        double relVelY = applyCircle.prevSpeedY - targetCircle.prevSpeedY;
        double vn = relVelX * nx + relVelY * ny;
        double vt = relVelX * tx + relVelY * ty;
        double dampNormal = cNormal * vn;
        double dampTangent = cTangent * vt;

        compX = (float) (magnitud * nx - dampNormal * nx - dampTangent * tx);
        compY = (float) (magnitud * ny - dampNormal * ny - dampTangent * ty);

        // energy: the damping takes cNormal vn^2 + cTangent vt^2 per time from the
        // pair's motion; it becomes heat, half for each circle (+ conduction)
        Scene s = applyCircle.actualScene;
        power = (float) (0.5 * (cNormal * vn * vn + cTangent * vt * vt)
                + s.conduction * (targetCircle.prevTemperature - applyCircle.prevTemperature));
    }
}

import Sim.Circle;
import Sim.Scene;

import Sim.Rgb;
import java.util.ArrayList;

// Two-planet collision: proto-Earth + Theia (like TierraTheia in the director).
// Main's scene: a big Theia (60% of the area) comes in grazing at 1.6x the
// escape velocity -> tears the mantle, throws debris and a moon forms.
public class Planets {

    // angleDeg: impact angle (0 = head-on)
    // vFactor: impact speed in multiples of escape velocity
    public static Scene tierraTheia(float R, float theiaFrac, float angleDeg, float vFactor) {
        return tierraTheia(R, theiaFrac, angleDeg, vFactor, 0.4f, 0.15f);
    }

    // cNormal / cTangent: damping; lower = more elastic impact, more debris
    public static Scene tierraTheia(float R, float theiaFrac, float angleDeg, float vFactor,
                                    float cNormal, float cTangent) {
        Scene s = new Scene();
        s.setGravity(0.0f);
        s.setGravityOpt(true);
        s.G = 0.12f;
        s.step = 0.08f;
        s.collisionK = 60.0f;
        s.cNormal = cNormal;
        s.cTangent = cTangent;
        // heat: low specific heat so the impact energy shows as glowing rock
        s.specificHeat = 0.01f;
        s.coolingCoef = 1e-4f;

        float r = R * (float) Math.sqrt(theiaFrac);
        float d0 = 5.0f * R;

        // Earth at the origin; Theia far to the left, higher up for an oblique impact
        ArrayList<Circle> earth = s.addPlanet(0, 0, R, 0.5f, 2.0f,
                Rgb.of(255, 170, 60), Rgb.of(60, 110, 200), Rgb.of(120, 190, 255));
        float mE = Scene.massOf(earth);

        float G = s.G;
        float mT = (float) (Math.PI * r * r * 1.2); // approximate mass, to compute the speed
        float M = mE + mT;
        float contact = R + r;
        float vEsc = (float) Math.sqrt(2 * G * M / contact);
        float vImp = vFactor * vEsc;
        // starting speed, from energy conservation
        float v0 = (float) Math.sqrt(Math.max(0.01, vImp * vImp - 2 * G * M * (1 / contact - 1 / d0)));
        // initial height so the angular momentum matches an impact at angleDeg
        float b = contact * vImp * (float) Math.sin(Math.toRadians(angleDeg)) / v0;

        ArrayList<Circle> theia = s.addPlanet(-d0, b, r, 0.45f, 2.0f,
                Rgb.of(255, 240, 150), Rgb.of(200, 70, 40), Rgb.of(255, 150, 80));
        mT = Scene.massOf(theia);
        M = mE + mT;

        // each body gets its share so the center of mass stays at rest
        Scene.push(theia, v0 * mE / M, 0);
        Scene.push(earth, -v0 * mT / M, 0);
        // the Earth spins a little
        Scene.spin(earth, 0, 0, 0.3f * (float) Math.sqrt(G * mE / R) / R);
        return s;
    }
}

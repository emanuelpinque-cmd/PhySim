package Game;

import java.awt.Color;

// What the GAME knows about a celestial body: name, looks, who it orbits.
// Where it is and how fast it moves always comes from PhySim (IO snapshot).
public record Body(String name, int handle, Body parent, float radius, float mass, Color color,
                   Color sky, float atmoC0, float atmoHeight, float atmoScale) {

    public boolean hasAtmosphere() { return atmoC0 > 0; }

    // fraction of the surface density at altitude h (0 outside the atmosphere)
    public float airDensity(double h) {
        if (!hasAtmosphere() || h >= atmoHeight) return 0;
        return (float) Math.exp(-Math.max(0, h) / atmoScale);
    }
}

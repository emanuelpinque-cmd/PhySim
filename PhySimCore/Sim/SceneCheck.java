package Sim;

// For the benchmark: max position difference between two scenes.
public class SceneCheck {
    public static double maxDiff(Scene a, Scene b) {
        double max = 0.0;
        for (Integer id : a.objects.keySet()) {
            ObjectSim x = a.objects.get(id), y = b.objects.get(id);
            max = Math.max(max, Math.abs(x.CoMx - y.CoMx) + Math.abs(x.CoMy - y.CoMy));
        }
        return max;
    }
}

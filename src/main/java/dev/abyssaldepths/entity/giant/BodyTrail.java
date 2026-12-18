package dev.abyssaldepths.entity.giant;

import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/**
 * The path the leviathan's head has swum along. Body segments are placed at
 * fixed distances along it, so the body follows the head like a real serpent.
 * Works the same on server (body hits) and client (drawing).
 */
public final class BodyTrail {
    private final List<Vec3d> points = new ArrayList<>();
    private final double step;
    private final int max;

    public BodyTrail(double step, double length) {
        this.step = step;
        this.max = (int) Math.ceil(length / step) + 8;
    }

    public void reset(Vec3d head, float yaw) {
        this.points.clear();
        Vec3d back = backward(yaw);
        for (int i = 0; i < this.max; i++) {
            this.points.add(head.add(back.multiply(i * this.step)));
        }
    }

    private static Vec3d backward(float yaw) {
        float r = yaw * MathHelper.RADIANS_PER_DEGREE;
        return new Vec3d(MathHelper.sin(r), 0.0, -MathHelper.cos(r));
    }

    public void update(Vec3d head, float yaw) {
        if (this.points.isEmpty() || this.points.get(0).squaredDistanceTo(head) > 400.0) {
            this.reset(head, yaw);
            return;
        }
        if (this.points.get(0).squaredDistanceTo(head) >= this.step * this.step) {
            this.points.add(0, head);
            if (this.points.size() > this.max) this.points.remove(this.points.size() - 1);
        }
    }

    /**
     * Samples count points along the trail, spacing apart, starting behind the
     * given head position. Each sample is {x, y, z, yaw, pitch}.
     */
    public List<double[]> sample(Vec3d head, int count, double spacing, double firstGap) {
        List<double[]> out = new ArrayList<>(count);
        if (this.points.isEmpty()) return out;
        List<Vec3d> path = new ArrayList<>(this.points.size() + 1);
        path.add(head);
        path.addAll(this.points);
        double want = firstGap;
        double walked = 0.0;
        int seg = 0;
        Vec3d a = path.get(0);
        Vec3d b = path.get(1 % path.size());
        double segLen = a.distanceTo(b);
        while (out.size() < count) {
            while (walked + segLen < want && seg < path.size() - 2) {
                walked += segLen;
                seg++;
                a = path.get(seg);
                b = path.get(seg + 1);
                segLen = a.distanceTo(b);
            }
            double t = segLen > 1e-6 ? MathHelper.clamp((want - walked) / segLen, 0.0, 1.5) : 0.0;
            Vec3d p = a.add(b.subtract(a).multiply(t));
            Vec3d dir = a.subtract(b);
            if (dir.lengthSquared() < 1e-8) dir = new Vec3d(0, 0, 1);
            double h = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
            double yaw = MathHelper.atan2(-dir.x, dir.z) * MathHelper.DEGREES_PER_RADIAN;
            double pitch = -MathHelper.atan2(dir.y, Math.max(h, 1e-6)) * MathHelper.DEGREES_PER_RADIAN;
            out.add(new double[]{p.x, p.y, p.z, yaw, pitch});
            want += spacing;
        }
        return out;
    }
}

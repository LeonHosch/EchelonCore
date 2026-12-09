package ekuzo.echeloncore.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;

/**
 * Glowing geometry for custom boss attack effects (Umbral Lich, Hollowed Penitent): camera-relative quads drawn on
 * both sides, in world coordinates. Use it with the additive lightning render type for light, and with debug quads
 * for dark shapes such as tar and black holes.
 *//** Camera-relative quads in the additive lightning render type, both sides. */
record FxDraw(PoseStack.Pose pose, VertexConsumer vertices, Vec3 camera) {
    /** How far above the ground flat shapes float. */
    static final float LIFT = 0.04F;

    static int argb(float alpha, int rgb) {
        return Math.max(0, Math.min(255, Math.round(alpha * 255))) << 24 | rgb;
    }

    void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color) {
        vertex(a, color); vertex(b, color); vertex(c, color); vertex(d, color);
        vertex(d, color); vertex(c, color); vertex(b, color); vertex(a, color);
    }

    void vertex(Vec3 world, int color) {
        vertices.addVertex(pose, (float) (world.x - camera.x), (float) (world.y - camera.y), (float) (world.z - camera.z))
                .setColor(color);
    }

    /** A flat strip on the ground from a to b. */
    void groundLine(Vec3 a, Vec3 b, float width, int color) {
        Vec3 direction = b.subtract(a);
        Vec3 side = new Vec3(-direction.z, 0, direction.x);
        if (side.lengthSqr() < 1.0E-6) return;
        side = side.normalize().scale(width / 2);
        Vec3 up = new Vec3(0, FxDraw.LIFT, 0);
        quad(a.add(side).add(up), b.add(side).add(up), b.subtract(side).add(up), a.subtract(side).add(up), color);
    }

    void ring(Vec3 center, float radius, float width, int color) {
        if (radius <= 0.01F) return;
        int segments = Math.max(16, (int) (radius * 10));
        float inner = Math.max(0, radius - width / 2), outer = radius + width / 2;
        for (int i = 0; i < segments; i++) {
            double a0 = i * Math.PI * 2 / segments, a1 = (i + 1) * Math.PI * 2 / segments;
            quad(onGround(center, a0, inner), onGround(center, a0, outer), onGround(center, a1, outer),
                    onGround(center, a1, inner), color);
        }
    }

    void disk(Vec3 center, float radius, int color) { ring(center, radius / 2, radius, color); }

    /** The outline of a circle sector (two edges and the arc). */
    void sector(Vec3 apex, float yaw, float half, float radius, float width, int color, boolean edges) {
        double base = Math.toRadians(yaw + 90);
        double from = base - Math.toRadians(half), to = base + Math.toRadians(half);
        int segments = 24;
        for (int i = 0; i < segments; i++) {
            double a0 = from + (to - from) * i / segments, a1 = from + (to - from) * (i + 1) / segments;
            quad(onGround(apex, a0, radius - width), onGround(apex, a0, radius), onGround(apex, a1, radius),
                    onGround(apex, a1, radius - width), color);
        }
        if (edges) {
            groundLine(apex, onGround(apex, from, radius), width, color);
            groundLine(apex, onGround(apex, to, radius), width, color);
        }
    }

    void sectorFill(Vec3 apex, float yaw, float half, float radius, int color) {
        if (radius <= 0.01F) return;
        double base = Math.toRadians(yaw + 90);
        double from = base - Math.toRadians(half), to = base + Math.toRadians(half);
        int segments = 24;
        for (int i = 0; i < segments; i++) {
            double a0 = from + (to - from) * i / segments, a1 = from + (to - from) * (i + 1) / segments;
            Vec3 center = apex.add(0, FxDraw.LIFT, 0);
            quad(center, onGround(apex, a0, radius), onGround(apex, a1, radius), center, color);
        }
    }

    Vec3 onGround(Vec3 center, double angle, double radius) {
        return center.add(Math.cos(angle) * radius, FxDraw.LIFT, Math.sin(angle) * radius);
    }

    /** Two crossed strips from a to b, one turned to the camera. */
    void beam(Vec3 a, Vec3 b, float width, int color) {
        Vec3 direction = b.subtract(a);
        Vec3 mid = a.add(b).scale(0.5).subtract(camera);
        Vec3 side = direction.cross(mid);
        if (side.lengthSqr() < 1.0E-8) return;
        side = side.normalize().scale(width);
        quad(a.add(side), a.subtract(side), b.subtract(side), b.add(side), color);
        Vec3 other = direction.cross(side);
        if (other.lengthSqr() > 1.0E-8) {
            other = other.normalize().scale(width);
            quad(a.add(other), a.subtract(other), b.subtract(other), b.add(other), color);
        }
    }

    /** A ring facing the camera, from inner to outer radius. */
    void faceRing(Vec3 center, float inner, float outer, int color) {
        Vec3 toCamera = camera.subtract(center);
        if (toCamera.lengthSqr() < 1.0E-6) return;
        Vec3 right = toCamera.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1.0E-6) right = new Vec3(1, 0, 0);
        right = right.normalize();
        Vec3 up = right.cross(toCamera).normalize();
        int segments = 32;
        for (int i = 0; i < segments; i++) {
            double a0 = i * Math.PI * 2 / segments, a1 = (i + 1) * Math.PI * 2 / segments;
            Vec3 d0 = right.scale(Math.cos(a0)).add(up.scale(Math.sin(a0)));
            Vec3 d1 = right.scale(Math.cos(a1)).add(up.scale(Math.sin(a1)));
            quad(center.add(d0.scale(inner)), center.add(d0.scale(outer)), center.add(d1.scale(outer)),
                    center.add(d1.scale(inner)), color);
        }
    }

    /** A filled disk facing the camera. */
    void faceDisk(Vec3 center, float radius, int color) { faceRing(center, 0, radius, color); }

    /** A square facing the camera. */
    void billboard(Vec3 at, float size, int color) {
        if (size <= 0) return;
        Vec3 toCamera = camera.subtract(at);
        Vec3 right = toCamera.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1.0E-6) right = new Vec3(1, 0, 0);
        right = right.normalize().scale(size);
        Vec3 up = right.cross(toCamera).normalize().scale(size);
        quad(at.subtract(right).subtract(up), at.add(right).subtract(up), at.add(right).add(up), at.subtract(right).add(up), color);
    }
}

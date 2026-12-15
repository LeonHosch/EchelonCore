package ekuzo.echeloncore.client;

import ekuzo.crazyworldprogression.client.WaypointClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/**
 * Echelon's guide arrow: a golden compass needle (gilded tip, dark oak tail, a gold pivot cap) inside a dark oak
 * rim with a gold trim ring, and a small parchment plate under it with the distance to the goal. CWP lays it flat like
 * a compass tipped toward the player; its colors are fixed (lit from one side of the screen).
 */
final class EchelonCompassArrow implements WaypointClient.ArrowStyle {
    private static final int GOLD = 0xF2C54A, GOLD_DEEP = 0xB8862A, GOLD_PALE = 0xFFF0B0;
    private static final int OAK = 0x4A2F18, OAK_DARK = 0x2A1A0E, OAK_LIGHT = 0x6B4423;
    private static final int RING_SEGMENTS = 28;

    private EchelonCompassArrow() { }

    static void register() { WaypointClient.setArrowStyle(new EchelonCompassArrow()); }

    @Override
    public void draw(WaypointClient.ArrowShape shape) {
        rim(shape);
        needle(shape);
        // Pivot cap: a small gold boss on both faces of the needle.
        for (int side = -1; side <= 1; side += 2) {
            Vec3 top = shape.center.add(shape.depth.scale(side * 1.9 * shape.pixel));
            for (int i = 0; i < 8; i++) {
                double a = Math.PI * 2 * i / 8, b = Math.PI * 2 * (i + 1) / 8;
                Vec3 p = shape.center.add(planar(shape, a, 1.8)).add(shape.depth.scale(side * 1.1 * shape.pixel));
                Vec3 q = shape.center.add(planar(shape, b, 1.8)).add(shape.depth.scale(side * 1.1 * shape.pixel));
                shape.triangle(top, p, q, argb(WaypointClient.ArrowShape.shade(GOLD_DEEP, a + shape.heading + 1)));
            }
        }
    }

    /** The needle: a flat diamond with a ridge; gilded toward the goal, dark oak behind. */
    private static void needle(WaypointClient.ArrowShape shape) {
        Vec3 tip = shape.along(13), tail = shape.along(-10);
        Vec3 left = shape.at(0, 0, 3.6), right = shape.at(0, Math.PI, 3.6);
        Vec3 up = shape.at(0, Math.PI / 2, 1.1), down = shape.at(0, -Math.PI / 2, 1.1);
        shape.triangle(tip, left, up, argb(GOLD));
        shape.triangle(tip, up, right, argb(GOLD_PALE));
        shape.triangle(tip, right, down, argb(GOLD_DEEP));
        shape.triangle(tip, down, left, argb(darker(GOLD_DEEP)));
        shape.triangle(tail, left, up, argb(OAK_LIGHT));
        shape.triangle(tail, up, right, argb(OAK));
        shape.triangle(tail, right, down, argb(OAK_DARK));
        shape.triangle(tail, down, left, argb(OAK_DARK));
        // A bright glint along the gilded ridge.
        Vec3 glintFrom = shape.along(3).add(shape.depth.scale(1.15 * shape.pixel));
        Vec3 glintTo = shape.along(11).add(shape.depth.scale(0.25 * shape.pixel));
        Vec3 across = shape.cross.scale(0.35 * shape.pixel);
        shape.quad(glintFrom.add(across), glintTo, glintTo, glintFrom.subtract(across), 0xFFFFF8D6);
    }

    /** The rim: a dark oak ring around the needle's pivot (in the needle's plane) with a gold trim inside. */
    private static void rim(WaypointClient.ArrowShape shape) {
        for (int i = 0; i < RING_SEGMENTS; i++) {
            double a = Math.PI * 2 * i / RING_SEGMENTS, b = Math.PI * 2 * (i + 1) / RING_SEGMENTS;
            // Lit from a fixed side of the screen, however the needle is turned.
            double lit = a + shape.heading;
            int oak = WaypointClient.ArrowShape.shade(OAK, lit);
            ring(shape, a, b, 15.0, 17.2, 0.0, argb(oak));
            ring(shape, a, b, 17.2, 17.2, 1.2, argb(darker(oak)));
            ring(shape, a, b, 14.0, 15.0, 0.0, argb(WaypointClient.ArrowShape.shade(GOLD, lit)));
            // Gold studs at the four quarters.
            if (i % (RING_SEGMENTS / 4) == 0) {
                double m = (a + b) / 2;
                Vec3 at = shape.center.add(planar(shape, m, 16.1));
                Vec3 s1 = shape.axis.scale(Math.cos(m) * 0.9 * shape.pixel).add(shape.cross.scale(Math.sin(m) * 0.9 * shape.pixel));
                Vec3 s2 = shape.axis.scale(-Math.sin(m) * 0.9 * shape.pixel).add(shape.cross.scale(Math.cos(m) * 0.9 * shape.pixel));
                Vec3 lift = shape.depth.scale(0.3 * shape.pixel);
                shape.quad(at.add(s1).add(lift), at.add(s2).add(lift), at.subtract(s1).add(lift), at.subtract(s2).add(lift), argb(GOLD_PALE));
            }
        }
    }

    /** A strip of the ring from angle a to b: radii inner..outer in the needle's plane, raised by {@code rise} along depth at the outer edge. */
    private static void ring(WaypointClient.ArrowShape shape, double a, double b, double inner, double outer, double rise, int color) {
        Vec3 lift = shape.depth.scale(rise * shape.pixel);
        Vec3 c = shape.center;
        if (rise != 0) {
            shape.quad(c.add(planar(shape, a, outer)).subtract(lift), c.add(planar(shape, b, outer)).subtract(lift),
                    c.add(planar(shape, b, outer)).add(lift), c.add(planar(shape, a, outer)).add(lift), color);
            return;
        }
        shape.quad(c.add(planar(shape, a, inner)), c.add(planar(shape, b, inner)),
                c.add(planar(shape, b, outer)), c.add(planar(shape, a, outer)), color);
    }

    /** An offset in the needle's plane (axis and cross) at angle {@code angle} (0 = toward the goal), radius in pixels. */
    private static Vec3 planar(WaypointClient.ArrowShape shape, double angle, double radius) {
        return shape.axis.scale(Math.cos(angle) * radius * shape.pixel).add(shape.cross.scale(Math.sin(angle) * radius * shape.pixel));
    }

    /** The parchment plate with the distance, under the rim. */
    @Override
    public void decorate(GuiGraphicsExtractor graphics, int x, int y, double blocks) {
        var font = Minecraft.getInstance().font;
        String text = blocks >= 1000 ? String.format(java.util.Locale.ROOT, "%.1f km", blocks / 1000.0) : Math.round(blocks) + " m";
        int width = font.width(text) + 10, top = y + 21, height = 12;
        int left = x - width / 2;
        graphics.fill(left - 1, top - 1, left + width + 1, top + height + 1, 0xFF2A1A0E);
        graphics.fill(left, top, left + width, top + height, 0xFFE9D9B0);
        graphics.fill(left, top + height - 2, left + width, top + height, 0xFFD2BB86);
        graphics.fill(left, top, left + 1, top + height, 0xFFC9A227);
        graphics.fill(left + width - 1, top, left + width, top + height, 0xFFC9A227);
        graphics.centeredText(font, Component.literal(text), x, top + 2, 0xFF3B2614);
    }

    private static int argb(int rgb) { return 0xFF000000 | (rgb & 0xFFFFFF); }

    private static int darker(int rgb) {
        return (((rgb >> 16) & 255) * 7 / 10) << 16 | (((rgb >> 8) & 255) * 7 / 10) << 8 | (rgb & 255) * 7 / 10;
    }
}

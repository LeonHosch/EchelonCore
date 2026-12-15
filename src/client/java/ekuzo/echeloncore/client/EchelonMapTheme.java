package ekuzo.echeloncore.client;

import com.google.gson.GsonBuilder;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Echelon's own JourneyMap UI theme, made entirely here: the theme file (JourneyMap's theme format, with Echelon's
 * values) and every image it names, painted in code in Echelon's dark oak, gold and parchment (buttons, toggles,
 * toolbars, the square and round minimap frames, compass points and all toolbar icons). Nothing is taken from another
 * theme. Images are painted at twice the size the theme file gives, so they stay crisp at larger GUI scales.
 */
final class EchelonMapTheme {
    /** Prefix of the square minimap's frame images (minimap/square/&lt;prefix&gt;top.png, ...). */
    private static final String SQUARE_PREFIX = "echelon_";
    /** Depth of the square minimap's frame images in pixels (drawn at half that in GUI pixels). */
    private static final int FRAME = 14;
    private static final Color INK = new Color(0x2A1A0E), OAK_DARK = new Color(0x341F10), OAK = new Color(0x4A2F18),
            OAK_LIGHT = new Color(0x6B4423), GOLD = new Color(0xC9A227), GOLD_DARK = new Color(0x7A5E14),
            GOLD_PALE = new Color(0xF4E08A), PARCHMENT = new Color(0xE6D3A3), PARCHMENT_DARK = new Color(0xC9B07A);
    /** The icons JourneyMap asks the theme for (icon/&lt;name&gt;.png). */
    static final String[] ICONS = {"about", "actions", "alert", "animals", "automap", "biome", "browser", "caves", "close",
            "colorpalette", "day", "delete", "disable", "follow", "grid", "keys", "layers", "monsters", "night", "options",
            "pets", "players", "reset", "savemap", "search", "server", "topo", "villagers", "waypoints", "zoomin", "zoomout"};

    private EchelonMapTheme() { }

    /** Writes the theme into {@code folder} (which should be empty). */
    static void write(Path folder, String name, String directory) throws IOException {
        Files.createDirectories(folder);
        Files.writeString(folder.resolve(name + ".theme2.json"), json(name, directory), StandardCharsets.UTF_8);
        for (String state : new String[] {"on", "off", "hover", "disabled"}) {
            png(folder, "control/button_" + state + ".png", button(state, false));
            png(folder, "control/toggle_" + state + ".png", button(state, true));
        }
        png(folder, "container/htoolbar_begin.png", toolbar(12, 48, true, 0));
        png(folder, "container/htoolbar_inner.png", toolbar(48, 48, true, 1));
        png(folder, "container/htoolbar_end.png", toolbar(12, 48, true, 2));
        png(folder, "container/vtoolbar_begin.png", toolbar(48, 12, false, 0));
        png(folder, "container/vtoolbar_inner.png", toolbar(48, 48, false, 1));
        png(folder, "container/vtoolbar_end.png", toolbar(48, 12, false, 2));
        for (String icon : ICONS) png(folder, "icon/" + icon + ".png", icon(icon));
        String[] edges = {"topleft", "top", "topright", "right", "bottomright", "bottom", "bottomleft", "left"};
        for (String edge : edges) png(folder, "minimap/square/" + SQUARE_PREFIX + edge + ".png", frame(edge));
        png(folder, "minimap/square/" + SQUARE_PREFIX + "compass_point.png", compassPoint());
        png(folder, "minimap/circle/compass_point.png", compassPoint());
        for (int size : new int[] {256, 512}) {
            png(folder, "minimap/circle/rim_" + size + ".png", rim(size));
            png(folder, "minimap/circle/mask_" + size + ".png", mask(size));
        }
    }

    // ---- The theme file ----

    static String json(String name, String directory) {
        Map<String, Object> theme = new LinkedHashMap<>();
        theme.put("schema", 2);
        theme.put("author", "Echelon");
        theme.put("name", name);
        theme.put("directory", directory);
        theme.put("container", Map.of("toolbar", map(
                "horizontal", toolbarSpec("h", image(6, 24), image(24, 24), image(6, 24)),
                "vertical", toolbarSpec("v", image(24, 6), image(24, 24), image(24, 6)))));
        theme.put("control", map("button", buttonSpec(), "toggle", buttonSpec()));
        theme.put("fullscreen", map("background", color("#1c120a", 1.0),
                "statusLabel", label(2, "#2a1a0e", 0.85, "#e6d3a3")));
        theme.put("icon", image(20, 20));
        Map<String, Object> circle = minimapSpec("");
        circle.put("rim256", image(256, 256));
        circle.put("mask256", image(256, 256));
        circle.put("rim512", image(512, 512));
        circle.put("mask512", image(512, 512));
        circle.put("rotates", false);
        Map<String, Object> square = minimapSpec(SQUARE_PREFIX);
        square.put("topLeft", image(FRAME / 2, FRAME / 2));
        square.put("top", image(1, FRAME / 2));
        square.put("topRight", image(FRAME / 2, FRAME / 2));
        square.put("right", image(FRAME / 2, 1));
        square.put("bottomRight", image(FRAME / 2, FRAME / 2));
        square.put("bottom", image(1, FRAME / 2));
        square.put("bottomLeft", image(FRAME / 2, FRAME / 2));
        square.put("left", image(FRAME / 2, 1));
        theme.put("minimap", map("circle", circle, "square", square));
        return new GsonBuilder().setPrettyPrinting().create().toJson(theme);
    }

    private static Map<String, Object> toolbarSpec(String prefix, Object begin, Object inner, Object end) {
        return map("useThemeImages", true, "prefix", prefix, "margin", 4, "padding", 3, "begin", begin, "inner", inner, "end", end);
    }

    private static Map<String, Object> buttonSpec() {
        Map<String, Object> spec = map("useThemeImages", true, "width", 22, "height", 22, "prefix", "",
                "tooltipOnStyle", "§e", "tooltipOffStyle", "§f", "tooltipDisabledStyle", "§7§o");
        spec.put("iconOn", color("#f6dc8a", 1.0));
        spec.put("iconOff", color("#e6d3a3", 1.0));
        spec.put("iconHoverOn", color("#ffffff", 1.0));
        spec.put("iconHoverOff", color("#fff4d6", 1.0));
        spec.put("iconDisabled", color("#6a5a48", 1.0));
        for (String state : new String[] {"buttonOn", "buttonOff", "buttonHoverOn", "buttonHoverOff", "buttonDisabled"})
            spec.put(state, color("#ffffff", 1.0));
        return spec;
    }

    private static Map<String, Object> minimapSpec(String prefix) {
        Map<String, Object> spec = new LinkedHashMap<>();
        spec.put("margin", 3);
        spec.put("labelTop", label(3, "#2a1a0e", 0.8, "#e6d3a3"));
        spec.put("labelTopInside", false);
        spec.put("labelBottom", label(3, "#2a1a0e", 0.8, "#e6d3a3"));
        spec.put("labelBottomInside", false);
        spec.put("compassLabel", label(0, "#2a1a0e", 0.0, "#3b2614"));
        spec.put("compassPoint", image(13, 13));
        spec.put("compassPointLabelPad", 4);
        spec.put("compassPointOffset", 1.0);
        spec.put("compassShowNorth", true);
        spec.put("compassShowSouth", true);
        spec.put("compassShowEast", true);
        spec.put("compassShowWest", true);
        spec.put("waypointOffset", -1.5);
        spec.put("reticle", color("#3b2614", 0.4));
        spec.put("reticleHeading", color("#7a1410", 0.55));
        spec.put("reticleThickness", 1.5);
        spec.put("reticleHeadingThickness", 2.0);
        spec.put("reticleOffsetOuter", -2);
        spec.put("reticleOffsetInner", -2);
        spec.put("frame", color("#ffffff", 1.0));
        spec.put("prefix", prefix);
        return spec;
    }

    private static Map<String, Object> label(int margin, String background, double alpha, String foreground) {
        return map("margin", margin, "background", color(background, alpha), "foreground", color(foreground, 1.0),
                "highlight", color("#ffffff", 1.0), "shadow", false);
    }

    private static Map<String, Object> image(int width, int height) {
        return map("width", width, "height", height, "color", "#ffffff", "alpha", 1.0);
    }

    private static Map<String, Object> color(String hex, double alpha) { return map("color", hex, "alpha", alpha); }

    private static Map<String, Object> map(Object... pairs) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) out.put((String) pairs[i], pairs[i + 1]);
        return out;
    }

    // ---- Images ----

    private static void png(Path folder, String file, BufferedImage image) throws IOException {
        Path out = folder.resolve(file);
        Files.createDirectories(out.getParent());
        ImageIO.write(image, "png", out.toFile());
    }

    private static BufferedImage paint(int width, int height, Consumer<Graphics2D> painter) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        painter.accept(g);
        g.dispose();
        return image;
    }

    /** A 44x44 oak plate: gold-edged and warm when on, darker when off, lighter on hover, grey-brown when disabled. */
    static BufferedImage button(String state, boolean toggle) {
        return paint(44, 44, g -> {
            Color edge = switch (state) {
                case "on" -> GOLD;
                case "hover" -> GOLD_PALE;
                case "disabled" -> new Color(0x4A3E32);
                default -> GOLD_DARK;
            };
            Color body = switch (state) {
                case "on" -> OAK_LIGHT;
                case "hover" -> new Color(0x7A4E28);
                case "disabled" -> new Color(0x3A3028);
                default -> OAK;
            };
            g.setColor(INK);
            g.fill(new RoundRectangle2D.Double(0, 0, 44, 44, 10, 10));
            g.setColor(edge);
            g.fill(new RoundRectangle2D.Double(2, 2, 40, 40, 8, 8));
            g.setColor(body);
            g.fill(new RoundRectangle2D.Double(5, 5, 34, 34, 6, 6));
            // Plank grain.
            g.setColor(new Color(0, 0, 0, 40));
            for (int y = 11; y < 38; y += 7) g.fillRect(7, y, 30, 1);
            g.setColor(new Color(255, 240, 200, state.equals("disabled") ? 10 : 45));
            g.fillRect(7, 6, 30, 2);
            if (toggle && state.equals("on")) {
                // A lit toggle: a soft gold glow inside the frame.
                g.setColor(new Color(0xF2, 0xC5, 0x4A, 70));
                g.setStroke(new BasicStroke(3f));
                g.draw(new RoundRectangle2D.Double(6.5, 6.5, 31, 31, 6, 6));
            }
            // Brass nails in the corners.
            g.setColor(state.equals("disabled") ? new Color(0x5A4E40) : GOLD_PALE);
            for (int[] nail : new int[][] {{7, 7}, {34, 7}, {7, 34}, {34, 34}}) g.fill(new Ellipse2D.Double(nail[0] - 1.5, nail[1] - 1.5, 3, 3));
        });
    }

    /** A toolbar piece: a dark oak strip with a gold line along both long edges ({@code part} 0 begin, 1 inner, 2 end). */
    static BufferedImage toolbar(int width, int height, boolean horizontal, int part) {
        return paint(width, height, g -> {
            int length = horizontal ? width : height, thick = horizontal ? height : width;
            for (int along = 0; along < length; along++)
                for (int across = 0; across < thick; across++) {
                    int edgeDistance = Math.min(across, thick - 1 - across);
                    if (part == 0) edgeDistance = Math.min(edgeDistance, along);
                    if (part == 2) edgeDistance = Math.min(edgeDistance, length - 1 - along);
                    Color c = edgeDistance < 2 ? INK : edgeDistance < 4 ? GOLD_DARK : edgeDistance < 5 ? GOLD
                            : (across / 6) % 2 == 0 ? OAK : OAK_DARK;
                    int x = horizontal ? along : across, y = horizontal ? across : along;
                    g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 235));
                    g.fillRect(x, y, 1, 1);
                }
        });
    }

    /**
     * A piece of the square minimap frame ({@link #FRAME} pixels deep): from the outside in a dark edge, oak with a
     * light top line, then gold trim next to the map; small gold studs in the corners.
     */
    static BufferedImage frame(String edge) {
        boolean corner = edge.length() > 6 && !edge.equals("bottom");
        int width = corner || edge.equals("left") || edge.equals("right") ? FRAME : 1;
        int height = corner || edge.equals("top") || edge.equals("bottom") ? FRAME : 1;
        boolean top = edge.startsWith("top"), bottom = edge.startsWith("bottom");
        boolean left = edge.endsWith("left"), right = edge.endsWith("right");
        return paint(width, height, g -> {
            for (int x = 0; x < width; x++)
                for (int y = 0; y < height; y++) {
                    int depth = 99;
                    if (top) depth = Math.min(depth, y);
                    if (bottom) depth = Math.min(depth, height - 1 - y);
                    if (left) depth = Math.min(depth, x);
                    if (right) depth = Math.min(depth, width - 1 - x);
                    g.setColor(frameColor(depth));
                    g.fillRect(x, y, 1, 1);
                }
            if (corner) {
                double cx = left ? 5 : FRAME - 5, cy = top ? 5 : FRAME - 5;
                g.setColor(GOLD_DARK);
                g.fill(new Ellipse2D.Double(cx - 3.5, cy - 3.5, 7, 7));
                g.setColor(GOLD);
                g.fill(new Ellipse2D.Double(cx - 2.5, cy - 2.5, 5, 5));
                g.setColor(GOLD_PALE);
                g.fill(new Ellipse2D.Double(cx - 2, cy - 2, 2, 2));
            }
        });
    }

    private static Color frameColor(int depth) {
        if (depth < 1) return INK;
        if (depth < 2) return OAK_LIGHT;
        if (depth < 8) return depth == 5 ? OAK_DARK : OAK;
        if (depth < 9) return INK;
        if (depth < 11) return GOLD;
        if (depth < 12) return GOLD_PALE;
        return GOLD_DARK;
    }

    /** The round plate behind a compass letter: parchment in an oak ring. */
    static BufferedImage compassPoint() {
        return paint(26, 26, g -> {
            g.setColor(INK);
            g.fill(new Ellipse2D.Double(0, 0, 26, 26));
            g.setColor(GOLD);
            g.fill(new Ellipse2D.Double(2, 2, 22, 22));
            g.setColor(PARCHMENT);
            g.fill(new Ellipse2D.Double(4, 4, 18, 18));
            g.setColor(new Color(0xF0E2BE));
            g.fill(new Ellipse2D.Double(6, 5, 10, 6));
        });
    }

    /** The round minimap's frame: an oak ring with gold trim inside and four studs. */
    static BufferedImage rim(int size) {
        return paint(size, size, g -> {
            double unit = size / 256.0;
            ring(g, size, 0, 14 * unit, INK);
            ring(g, size, 2 * unit, 12 * unit, OAK);
            ring(g, size, 4 * unit, 2 * unit, OAK_LIGHT);
            ring(g, size, 12 * unit, 4 * unit, GOLD);
            ring(g, size, 15 * unit, 1.5 * unit, GOLD_DARK);
            double c = size / 2.0, r = c - 7 * unit;
            for (int i = 0; i < 4; i++) {
                double a = Math.PI / 4 + i * Math.PI / 2;
                double x = c + Math.cos(a) * r, y = c + Math.sin(a) * r;
                g.setColor(GOLD_DARK);
                g.fill(new Ellipse2D.Double(x - 6 * unit, y - 6 * unit, 12 * unit, 12 * unit));
                g.setColor(GOLD);
                g.fill(new Ellipse2D.Double(x - 4.5 * unit, y - 4.5 * unit, 9 * unit, 9 * unit));
            }
        });
    }

    private static void ring(Graphics2D g, int size, double inset, double width, Color color) {
        g.setColor(color);
        g.setStroke(new BasicStroke((float) width));
        double half = width / 2;
        g.draw(new Ellipse2D.Double(inset + half, inset + half, size - 2 * (inset + half), size - 2 * (inset + half)));
    }

    /** Where the round minimap shows the map: a white disc. */
    static BufferedImage mask(int size) {
        return paint(size, size, g -> {
            g.setColor(Color.WHITE);
            g.fill(new Ellipse2D.Double(0, 0, size, size));
        });
    }

    // ---- Icons: white glyphs (JourneyMap tints them), 40x40 with a dark outline ----

    static BufferedImage icon(String name) {
        BufferedImage glyph = paint(40, 40, g -> {
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            glyph(g, name);
        });
        // Outline: every transparent pixel next to the glyph becomes a dark ink edge.
        BufferedImage out = new BufferedImage(40, 40, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < 40; x++)
            for (int y = 0; y < 40; y++) {
                int alpha = glyph.getRGB(x, y) >>> 24;
                if (alpha > 0) {
                    out.setRGB(x, y, glyph.getRGB(x, y));
                    continue;
                }
                int near = 0;
                for (int dx = -2; dx <= 2; dx++)
                    for (int dy = -2; dy <= 2; dy++) {
                        int nx = x + dx, ny = y + dy;
                        if (nx >= 0 && ny >= 0 && nx < 40 && ny < 40) near = Math.max(near, glyph.getRGB(nx, ny) >>> 24);
                    }
                if (near > 0) out.setRGB(x, y, (Math.min(200, near) << 24) | 0x1A1008);
            }
        return out;
    }

    private static void glyph(Graphics2D g, String name) {
        switch (name) {
            case "close", "delete" -> {
                g.drawLine(11, 11, 29, 29);
                g.drawLine(29, 11, 11, 29);
                if (name.equals("delete")) g.drawRect(6, 6, 28, 28);
            }
            case "zoomin" -> {
                g.drawLine(20, 9, 20, 31);
                g.drawLine(9, 20, 31, 20);
            }
            case "zoomout" -> g.drawLine(9, 20, 31, 20);
            case "follow" -> {
                g.draw(new Ellipse2D.Double(9, 9, 22, 22));
                g.fill(new Ellipse2D.Double(16, 16, 8, 8));
                g.drawLine(20, 3, 20, 8);
                g.drawLine(20, 32, 20, 37);
                g.drawLine(3, 20, 8, 20);
                g.drawLine(32, 20, 37, 20);
            }
            case "search" -> {
                g.draw(new Ellipse2D.Double(7, 7, 18, 18));
                g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.drawLine(23, 23, 33, 33);
            }
            case "options" -> {
                g.draw(new Ellipse2D.Double(13, 13, 14, 14));
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    g.drawLine((int) (20 + Math.cos(a) * 10), (int) (20 + Math.sin(a) * 10),
                            (int) (20 + Math.cos(a) * 15), (int) (20 + Math.sin(a) * 15));
                }
            }
            case "waypoints" -> {
                Path2D pin = new Path2D.Double();
                pin.moveTo(20, 36);
                pin.curveTo(10, 24, 8, 18, 8, 15);
                pin.curveTo(8, 8, 14, 4, 20, 4);
                pin.curveTo(26, 4, 32, 8, 32, 15);
                pin.curveTo(32, 18, 30, 24, 20, 36);
                g.draw(pin);
                g.fill(new Ellipse2D.Double(16, 11, 8, 8));
            }
            case "day" -> {
                g.fill(new Ellipse2D.Double(13, 13, 14, 14));
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    g.drawLine((int) (20 + Math.cos(a) * 11), (int) (20 + Math.sin(a) * 11),
                            (int) (20 + Math.cos(a) * 16), (int) (20 + Math.sin(a) * 16));
                }
            }
            case "night" -> {
                g.fill(new Arc2D.Double(8, 6, 26, 26, 60, 240, Arc2D.CHORD));
                g.setComposite(java.awt.AlphaComposite.Clear);
                g.fill(new Ellipse2D.Double(15, 4, 24, 24));
                g.setComposite(java.awt.AlphaComposite.SrcOver);
            }
            case "topo" -> {
                for (int i = 0; i < 3; i++) {
                    Path2D wave = new Path2D.Double();
                    int y = 11 + i * 9;
                    wave.moveTo(5, y);
                    wave.curveTo(12, y - 6, 18, y + 6, 25, y);
                    wave.curveTo(29, y - 3, 33, y - 3, 35, y);
                    g.draw(wave);
                }
            }
            case "biome" -> {
                Path2D leaf = new Path2D.Double();
                leaf.moveTo(8, 32);
                leaf.curveTo(8, 14, 20, 6, 34, 6);
                leaf.curveTo(34, 22, 24, 32, 8, 32);
                g.draw(leaf);
                g.drawLine(10, 30, 26, 14);
            }
            case "caves" -> {
                g.draw(new Arc2D.Double(7, 9, 26, 36, 0, 180, Arc2D.OPEN));
                g.drawLine(4, 33, 36, 33);
            }
            case "layers" -> {
                for (int i = 0; i < 3; i++) {
                    int y = 10 + i * 8;
                    Path2D diamond = new Path2D.Double();
                    diamond.moveTo(6, y + 4);
                    diamond.lineTo(20, y - 2);
                    diamond.lineTo(34, y + 4);
                    diamond.lineTo(20, y + 10);
                    diamond.closePath();
                    g.draw(diamond);
                }
            }
            case "players", "villagers" -> {
                g.fill(new Ellipse2D.Double(13, 5, 14, 14));
                g.fill(new Arc2D.Double(6, 21, 28, 26, 0, 180, Arc2D.CHORD));
                if (name.equals("villagers")) g.fillRect(18, 15, 4, 8);
            }
            case "monsters" -> {
                g.fill(new Ellipse2D.Double(8, 5, 24, 22));
                g.fillRect(13, 24, 14, 9);
                g.setComposite(java.awt.AlphaComposite.Clear);
                g.fill(new Ellipse2D.Double(12, 13, 6, 6));
                g.fill(new Ellipse2D.Double(22, 13, 6, 6));
                g.fillRect(17, 27, 2, 6);
                g.fillRect(21, 27, 2, 6);
                g.setComposite(java.awt.AlphaComposite.SrcOver);
            }
            case "animals" -> {
                g.fill(new Ellipse2D.Double(12, 19, 16, 14));
                g.fill(new Ellipse2D.Double(6, 11, 7, 8));
                g.fill(new Ellipse2D.Double(14, 5, 7, 8));
                g.fill(new Ellipse2D.Double(23, 6, 7, 8));
                g.fill(new Ellipse2D.Double(29, 13, 7, 8));
            }
            case "pets" -> {
                Path2D heart = new Path2D.Double();
                heart.moveTo(20, 34);
                heart.curveTo(4, 22, 4, 8, 13, 8);
                heart.curveTo(17, 8, 20, 12, 20, 14);
                heart.curveTo(20, 12, 23, 8, 27, 8);
                heart.curveTo(36, 8, 36, 22, 20, 34);
                g.fill(heart);
            }
            case "grid" -> {
                g.setStroke(new BasicStroke(3f));
                for (int i = 0; i < 4; i++) {
                    g.drawLine(6 + i * 9, 6, 6 + i * 9, 33);
                    g.drawLine(6, 6 + i * 9, 33, 6 + i * 9);
                }
            }
            case "keys" -> {
                g.draw(new Ellipse2D.Double(5, 12, 14, 14));
                g.drawLine(19, 19, 35, 19);
                g.drawLine(29, 19, 29, 26);
                g.drawLine(34, 19, 34, 24);
            }
            case "alert" -> {
                Path2D triangle = new Path2D.Double();
                triangle.moveTo(20, 5);
                triangle.lineTo(36, 34);
                triangle.lineTo(4, 34);
                triangle.closePath();
                g.draw(triangle);
                g.drawLine(20, 15, 20, 24);
                g.fill(new Ellipse2D.Double(18, 27, 4, 4));
            }
            case "about" -> {
                g.draw(new Ellipse2D.Double(5, 5, 30, 30));
                g.drawLine(20, 18, 20, 28);
                g.fill(new Ellipse2D.Double(18, 10, 4, 4));
            }
            case "automap", "reset" -> {
                g.draw(new Arc2D.Double(8, 8, 24, 24, 40, 280, Arc2D.OPEN));
                Path2D head = new Path2D.Double();
                head.moveTo(30, 5);
                head.lineTo(31, 14);
                head.lineTo(22, 13);
                g.draw(head);
                if (name.equals("automap")) g.fill(new Ellipse2D.Double(17, 17, 6, 6));
            }
            case "savemap" -> {
                g.drawLine(20, 5, 20, 24);
                g.drawLine(12, 17, 20, 25);
                g.drawLine(28, 17, 20, 25);
                g.drawLine(7, 33, 33, 33);
            }
            case "disable" -> {
                g.draw(new Ellipse2D.Double(6, 6, 28, 28));
                g.drawLine(10, 30, 30, 10);
            }
            case "colorpalette" -> {
                g.draw(new Ellipse2D.Double(5, 7, 30, 26));
                for (int[] dot : new int[][] {{12, 14}, {20, 11}, {28, 15}, {27, 23}}) g.fill(new Ellipse2D.Double(dot[0] - 2.5, dot[1] - 2.5, 5, 5));
            }
            case "browser" -> {
                g.draw(new Ellipse2D.Double(5, 5, 30, 30));
                g.draw(new Ellipse2D.Double(13, 5, 14, 30));
                g.drawLine(6, 20, 34, 20);
            }
            case "server" -> {
                g.drawRect(7, 6, 26, 10);
                g.drawRect(7, 23, 26, 10);
                g.fill(new Ellipse2D.Double(11, 9, 4, 4));
                g.fill(new Ellipse2D.Double(11, 26, 4, 4));
            }
            default -> {
                // "actions" and anything new: three dots.
                for (int i = 0; i < 3; i++) g.fill(new Ellipse2D.Double(7 + i * 10, 17, 6, 6));
            }
        }
    }
}

package ekuzo.echeloncore.client;

import ekuzo.crazyworldprogression.client.map.MapStyle;
import ekuzo.echeloncore.EchelonCore;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Echelon's medieval look for JourneyMap:
 * <ul>
 *   <li>CWP's map layers (roads, the route, quests) in ink and parchment colors with a sealed scroll as quest icon;</li>
 *   <li>a JourneyMap UI theme "Echelon" (toolbars, buttons, minimap frames), made from one of JourneyMap's own
 *       themes on this computer with every color and image turned into Echelon's dark oak, gold and parchment. It is
 *       made once per version in journeymap/icon/theme/echelon, set as the default theme and made the active theme
 *       each time a world is joined and while playing (see {@link #forceTheme()}; the fullscreen map's theme button,
 *       a square minimap and parchment map colors: {@link EchelonJourneyMap});</li>
 *   <li>a dark oak frame with gold trim and corner studs around the fullscreen map.</li>
 * </ul>
 * Without JourneyMap only the colors are set (they are unused then).
 */
final class EchelonMapLook {
    static final String THEME = "Echelon";
    /**
     * The theme's folder. JourneyMap makes resource locations from it (journeymap:theme/&lt;folder&gt;/...), and those
     * only allow lowercase letters: a folder "Echelon" breaks its images and buttons.
     */
    static final String DIRECTORY = "echelon";
    /** Raise to make the theme again (after changing how it is made). */
    private static final int THEME_VERSION = 3;
    private static final int OAK_DARK = 0xFF2A1A0E, OAK = 0xFF4A2F18, OAK_LIGHT = 0xFF6B4423;
    private static final int GOLD = 0xFFC9A227, GOLD_DARK = 0xFF7A5E14;
    /** Light to dark: what JourneyMap's colors and images are mapped onto, by brightness. */
    private static final int[][] RAMP = {
            {0x16, 0x0E, 0x07}, {0x2A, 0x1A, 0x0E}, {0x4A, 0x2F, 0x18}, {0x6B, 0x44, 0x23},
            {0x7A, 0x5E, 0x14}, {0xC9, 0xA2, 0x27}, {0xD2, 0xBB, 0x86}, {0xF0, 0xE2, 0xBE}};
    private static final Pattern COLOR = Pattern.compile("#([0-9a-fA-F]{6})");
    private static final AtomicBoolean MADE = new AtomicBoolean();
    private static final java.util.Set<net.minecraft.client.gui.screens.Screen> FRAMED =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    /** Set after setting the theme failed once: no more warnings or config writes for this session. */
    private static boolean forceFailed;

    private EchelonMapLook() { }

    static void register() {
        MapStyle.roadColor = 0xFFD9C08C;
        MapStyle.roadEdgeColor = 0xFF3B2614;
        MapStyle.routeColor = 0xFFE9C25A;
        MapStyle.routeEdgeColor = 0xFF7A1410;
        MapStyle.questColor = 0xFFE6D3A3;
        MapStyle.trackedQuestColor = 0xFFE0A32E;
        MapStyle.questIcon = Identifier.fromNamespaceAndPath(EchelonCore.MOD_ID, "textures/map/quest_scroll.png");
        MapStyle.questIconSize = 32;
        MapStyle.tintQuestIcon = false;
        MapStyle.labelBackground = 0x2A1A0E;
        MapStyle.labelBackgroundOpacity = 0.75F;
        if (!FabricLoader.getInstance().isModLoaded("journeymap")) return;
        // JourneyMap unpacks its own themes on its first start, so this is tried again when a world is joined.
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> makeThemeLater(null));
        // On joining a world Echelon is made the active theme again, also when the player picked another one.
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> makeThemeLater(client));
        // AFTER_INIT runs again on every resize: the frame is hooked once per screen.
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!screen.getClass().getName().equals("journeymap.client.ui.fullscreen.Fullscreen") || !FRAMED.add(screen)) return;
            ScreenEvents.afterExtract(screen).register((shown, graphics, mouseX, mouseY, delta) ->
                    frame(graphics, shown.width, shown.height));
        });
        EchelonJourneyMap.register();
    }

    static boolean themeMade() { return MADE.get(); }

    /** The oak frame around the fullscreen map. */
    private static void frame(GuiGraphicsExtractor graphics, int width, int height) {
        int edge = 4;
        graphics.fill(0, 0, width, edge, OAK);
        graphics.fill(0, height - edge, width, height, OAK);
        graphics.fill(0, 0, edge, height, OAK);
        graphics.fill(width - edge, 0, width, height, OAK);
        graphics.fill(0, 0, width, 1, OAK_DARK);
        graphics.fill(0, height - 1, width, height, OAK_DARK);
        graphics.fill(0, 0, 1, height, OAK_DARK);
        graphics.fill(width - 1, 0, width, height, OAK_DARK);
        graphics.fill(1, 1, width - 1, 2, OAK_LIGHT);
        graphics.outline(edge, edge, width - 2 * edge, height - 2 * edge, GOLD);
        int[][] studs = {{0, 0}, {width - 7, 0}, {0, height - 7}, {width - 7, height - 7}};
        for (int[] stud : studs) {
            graphics.fill(stud[0], stud[1], stud[0] + 7, stud[1] + 7, GOLD_DARK);
            graphics.fill(stud[0] + 1, stud[1] + 1, stud[0] + 6, stud[1] + 6, GOLD);
            graphics.fill(stud[0] + 2, stud[1] + 2, stud[0] + 3, stud[1] + 3, 0xFFF4E08A);
        }
    }

    /** Makes the theme off the client thread, then (with a client, after joining a world) makes it the active one. */
    private static void makeThemeLater(Minecraft client) {
        if (MADE.get()) {
            if (client != null) client.execute(EchelonMapLook::forceTheme);
            return;
        }
        Thread thread = new Thread(() -> {
            makeTheme();
            if (!MADE.get()) return;
            if (client != null) client.execute(EchelonMapLook::forceTheme);
            else writeThemeName();
        }, "Echelon JourneyMap theme");
        thread.setDaemon(true);
        thread.start();
    }

    private static synchronized void makeTheme() {
        if (MADE.get()) return;
        Path themes = FabricLoader.getInstance().getGameDir().resolve("journeymap").resolve("icon").resolve("theme");
        Path target = themes.resolve(DIRECTORY);
        Path marker = target.resolve(".echelon-version");
        try {
            if (Files.isRegularFile(marker) && Files.readString(marker).trim().equals(String.valueOf(THEME_VERSION))) {
                MADE.set(true);
                return;
            }
            Path source = sourceTheme(themes);
            if (source == null) return;
            // Version 1 used the folder "Echelon", which JourneyMap cannot load (same folder on Windows).
            Path legacy = themes.resolve(THEME);
            if (Files.exists(legacy)) deleteTree(legacy);
            if (Files.exists(target)) deleteTree(target);
            Files.createDirectories(target);
            try (Stream<Path> files = Files.walk(source)) {
                for (Path file : files.toList()) {
                    Path relative = source.relativize(file);
                    Path out = target.resolve(relative.toString());
                    if (Files.isDirectory(file)) {
                        Files.createDirectories(out);
                    } else if (file.getFileName().toString().endsWith(".theme2.json")) {
                        Files.writeString(target.resolve(THEME + ".theme2.json"),
                                themeJson(Files.readString(file, StandardCharsets.UTF_8), source.getFileName().toString()),
                                StandardCharsets.UTF_8);
                    } else if (file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")) {
                        Files.createDirectories(out.getParent());
                        BufferedImage image = ImageIO.read(file.toFile());
                        if (image == null) Files.copy(file, out);
                        else ImageIO.write(recolor(image), "png", out.toFile());
                    } else {
                        Files.createDirectories(out.getParent());
                        Files.copy(file, out);
                    }
                }
            }
            fillGaps(themes, source, target);
            Path defaults = themes.resolve("default.theme.config");
            if (!Files.exists(defaults) || Files.readString(defaults).contains("\"" + THEME + "\""))
                Files.writeString(defaults, "{\n  \"directory\": \"" + DIRECTORY + "\",\n  \"filename\": \"" + THEME
                        + "\",\n  \"name\": \"" + THEME + "\"\n}\n", StandardCharsets.UTF_8);
            Files.writeString(marker, String.valueOf(THEME_VERSION));
            MADE.set(true);
            EchelonCore.LOGGER.info("Made the Echelon JourneyMap theme from {}", source.getFileName());
        } catch (IOException | RuntimeException exception) {
            EchelonCore.LOGGER.warn("Could not make the Echelon JourneyMap theme: {}", exception.toString());
        }
    }

    /**
     * Makes Echelon JourneyMap's active theme. JourneyMap keeps the active theme's name in its core properties
     * ({@code CoreProperties.themeName}, saved as "themeName" in journeymap/config/&lt;version&gt;/journeymap.core.config)
     * and loads the theme of that name from journeymap/icon/theme with {@code ThemeLoader.getThemeByName}.
     * {@code ThemeLoader.setCurrentTheme} sets the name, reloads the theme and resets the minimap; the properties are
     * then saved so the choice stays. All by reflection, so nothing breaks when JourneyMap is missing or different;
     * if it fails, the name is written into JourneyMap's config file for the next start.
     */
    static void forceTheme() {
        if (forceFailed) return;
        try {
            Class<?> loader = Class.forName("journeymap.client.io.ThemeLoader");
            Object current = loader.getMethod("getCurrentTheme").invoke(null);
            if (current != null && THEME.equals(current.getClass().getField("name").get(current))) return;
            Object theme = loader.getMethod("getThemeByName", String.class).invoke(null, THEME);
            // Unknown names give JourneyMap's default theme back.
            if (theme == null || !THEME.equals(theme.getClass().getField("name").get(theme)))
                throw new IllegalStateException("JourneyMap does not know the theme " + THEME);
            loader.getMethod("setCurrentTheme", theme.getClass()).invoke(null, theme);
            Object journeyMap = Class.forName("journeymap.client.JourneymapClient").getMethod("getInstance").invoke(null);
            Object properties = journeyMap.getClass().getMethod("getCoreProperties").invoke(journeyMap);
            properties.getClass().getMethod("save").invoke(properties);
            EchelonCore.LOGGER.info("Made {} the active JourneyMap theme", THEME);
            return;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException exception) {
            Throwable cause = exception instanceof java.lang.reflect.InvocationTargetException invocation
                    && invocation.getCause() != null ? invocation.getCause() : exception;
            EchelonCore.LOGGER.warn("Could not make {} the active JourneyMap theme: {}", THEME, cause.toString());
            forceFailed = true;
            writeThemeName();
        }
    }

    /** Writes Echelon as "themeName" into JourneyMap's core config files; JourneyMap reads it on its next start. */
    private static void writeThemeName() {
        Path configs = FabricLoader.getInstance().getGameDir().resolve("journeymap").resolve("config");
        if (!Files.isDirectory(configs)) return;
        try (Stream<Path> files = Files.walk(configs, 2)) {
            for (Path file : files.filter(f -> f.getFileName().toString().equals("journeymap.core.config")).toList()) {
                String text = Files.readString(file, StandardCharsets.UTF_8);
                String changed = withThemeName(text);
                if (!changed.equals(text)) Files.writeString(file, changed, StandardCharsets.UTF_8);
            }
        } catch (IOException | RuntimeException exception) {
            EchelonCore.LOGGER.warn("Could not write the JourneyMap theme name: {}", exception.toString());
        }
    }

    /** The config text with "themeName" set to Echelon (unchanged if it has no such entry). */
    static String withThemeName(String config) {
        return config.replaceFirst("(\"themeName\"\\s*:\\s*)\"[^\"]*\"", "$1\"" + THEME + "\"");
    }

    /**
     * Images the source theme lacks (the Victorian theme has no icon/server.png, for one) taken from JourneyMap's other
     * themes, recolored the same way, so JourneyMap finds every image it asks for.
     */
    private static void fillGaps(Path themes, Path source, Path target) throws IOException {
        List<Path> others;
        try (Stream<Path> folders = Files.list(themes)) {
            others = folders.filter(Files::isDirectory).filter(folder -> !folder.equals(source))
                    .filter(folder -> !folder.getFileName().toString().equalsIgnoreCase(DIRECTORY))
                    .filter(EchelonMapLook::hasThemeFile).sorted().toList();
        }
        for (Path other : others) {
            try (Stream<Path> files = Files.walk(other)) {
                for (Path file : files.filter(Files::isRegularFile).toList()) {
                    if (!file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")) continue;
                    Path out = target.resolve(other.relativize(file).toString());
                    if (Files.exists(out)) continue;
                    BufferedImage image = ImageIO.read(file.toFile());
                    if (image == null) continue;
                    Files.createDirectories(out.getParent());
                    ImageIO.write(recolor(image), "png", out.toFile());
                }
            }
        }
    }

    /** One of JourneyMap's themes to start from: a Victorian one if there is one (closest to medieval), else any. */
    private static Path sourceTheme(Path themes) throws IOException {
        if (!Files.isDirectory(themes)) return null;
        List<Path> candidates;
        try (Stream<Path> folders = Files.list(themes)) {
            candidates = folders.filter(Files::isDirectory)
                    .filter(folder -> !folder.getFileName().toString().equalsIgnoreCase(DIRECTORY))
                    .filter(EchelonMapLook::hasThemeFile)
                    .sorted(Comparator.comparing((Path folder) -> !folder.getFileName().toString().toLowerCase(Locale.ROOT)
                            .contains("victorian")).thenComparing(folder -> folder.getFileName().toString()))
                    .toList();
        }
        return candidates.isEmpty() ? null : candidates.getFirst();
    }

    private static boolean hasThemeFile(Path folder) {
        try (Stream<Path> files = Files.list(folder)) {
            return files.anyMatch(file -> file.getFileName().toString().endsWith(".theme2.json"));
        } catch (IOException exception) {
            return false;
        }
    }

    /** The source theme's definition with Echelon's name and folder, and every color mapped onto Echelon's colors. */
    static String themeJson(String json, String sourceFolder) {
        String out = json.replaceAll("\"name\"\\s*:\\s*\"[^\"]*\"", "\"name\": \"" + THEME + "\"")
                .replaceAll("\"directory\"\\s*:\\s*\"[^\"]*\"", "\"directory\": \"" + DIRECTORY + "\"")
                .replaceAll("\"author\"\\s*:\\s*\"[^\"]*\"", "\"author\": \"Echelon (from " + sourceFolder.replace("\"", "") + ")\"");
        Matcher matcher = COLOR.matcher(out);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            int rgb = Integer.parseInt(matcher.group(1), 16);
            // White leaves images as they are: keep it.
            String mapped = rgb == 0xFFFFFF ? matcher.group(0) : String.format(Locale.ROOT, "#%06x", map(rgb));
            matcher.appendReplacement(result, mapped);
        }
        matcher.appendTail(result);
        return result.toString();
    }

    /** Every pixel by its brightness onto the oak-gold-parchment ramp; transparency stays. */
    static BufferedImage recolor(BufferedImage image) {
        BufferedImage out = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < image.getHeight(); y++)
            for (int x = 0; x < image.getWidth(); x++) {
                int argb = image.getRGB(x, y);
                out.setRGB(x, y, (argb & 0xFF000000) | map(argb & 0xFFFFFF));
            }
        return out;
    }

    static int map(int rgb) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        double light = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0;
        double position = light * (RAMP.length - 1);
        int low = Math.min(RAMP.length - 2, (int) Math.floor(position));
        double t = position - low;
        int[] a = RAMP[low], c = RAMP[low + 1];
        int nr = (int) Math.round(a[0] + (c[0] - a[0]) * t), ng = (int) Math.round(a[1] + (c[1] - a[1]) * t),
                nb = (int) Math.round(a[2] + (c[2] - a[2]) * t);
        return (nr << 16) | (ng << 8) | nb;
    }

    private static void deleteTree(Path root) throws IOException {
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }
}

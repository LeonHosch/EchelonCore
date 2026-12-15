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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

/**
 * Echelon's medieval look for JourneyMap:
 * <ul>
 *   <li>CWP's map layers (roads, the route, quests) in ink and parchment colors with a sealed scroll as quest icon;</li>
 *   <li>Echelon's own JourneyMap UI theme "Echelon" (toolbars, buttons, icons, minimap frames), painted entirely in
 *       code by {@link EchelonMapTheme} (no other theme is copied or used). It is written once per version to
 *       journeymap/icon/theme/echelon, set as the default theme and made the active theme once, when a new version
 *       of its files was written (see {@link #forceTheme()}); after that the player's choice stays (minimap shape, size
 *       and map colors are JourneyMap's own, see {@link EchelonJourneyMap});</li>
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
    /**
     * Raise to make the theme again (after changing how it is made). Versions 1 to 3 were recolored copies of another
     * theme; version 4 and later are Echelon's own and replace those files completely.
     */
    private static final int THEME_VERSION = 5;
    private static final int OAK_DARK = 0xFF2A1A0E, OAK = 0xFF4A2F18, OAK_LIGHT = 0xFF6B4423;
    private static final int GOLD = 0xFFC9A227, GOLD_DARK = 0xFF7A5E14;
    private static final AtomicBoolean MADE = new AtomicBoolean();
    /** The screen events each fullscreen map was framed on (Fabric makes new ones on every init and resize). */
    private static final java.util.Map<net.minecraft.client.gui.screens.Screen, Object> FRAMED = new java.util.WeakHashMap<>();
    /** Set after setting the theme failed once: no more warnings or config writes for this session. */
    private static boolean forceFailed;
    /** Set when the theme's files were written this session: JourneyMap may hold the old ones and must reload. */
    private static volatile boolean reloadPending;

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
        // Written right away, before JourneyMap first loads its theme; tried again when a world is joined.
        makeTheme();
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> makeThemeLater(null));
        // On joining a world Echelon becomes the active theme if its files were just written (once per version).
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> makeThemeLater(client));
        // AFTER_INIT runs again on every init and resize, with new screen events: the frame is hooked again then.
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!screen.getClass().getName().equals("journeymap.client.ui.fullscreen.Fullscreen")) return;
            Object events = ScreenEvents.afterExtract(screen);
            if (FRAMED.get(screen) == events) return;
            FRAMED.put(screen, events);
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
            // Version 1 used the folder "Echelon", which JourneyMap cannot load (same folder on Windows).
            Path legacy = themes.resolve(THEME);
            if (Files.exists(legacy)) deleteTree(legacy);
            if (Files.exists(target)) deleteTree(target);
            EchelonMapTheme.write(target, THEME, DIRECTORY);
            Path defaults = themes.resolve("default.theme.config");
            if (!Files.exists(defaults) || Files.readString(defaults).contains("\"" + THEME + "\""))
                Files.writeString(defaults, "{\n  \"directory\": \"" + DIRECTORY + "\",\n  \"filename\": \"" + THEME
                        + "\",\n  \"name\": \"" + THEME + "\"\n}\n", StandardCharsets.UTF_8);
            Files.writeString(marker, String.valueOf(THEME_VERSION));
            MADE.set(true);
            reloadPending = true;
            EchelonCore.LOGGER.info("Made the Echelon JourneyMap theme");
        } catch (IOException | RuntimeException exception) {
            EchelonCore.LOGGER.warn("Could not make the Echelon JourneyMap theme: {}", exception.toString());
        }
    }

    /**
     * Makes Echelon JourneyMap's active theme, once after its files were (re)written. JourneyMap keeps the active theme's name in its core properties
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
            // Only once, after new theme files were written: otherwise the player's (or server's) choice stays.
            if (!reloadPending) return;
            reloadPending = false;
            // Drop the images JourneyMap loaded from the old files, so the new ones are read.
            Class<?> cache = Class.forName("journeymap.client.texture.TextureCache");
            cache.getMethod("purgeThemeImages", java.util.Map.class).invoke(null, cache.getField("themeImages").get(null));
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

    private static void deleteTree(Path root) throws IOException {
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }
}

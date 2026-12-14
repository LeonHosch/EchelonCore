package ekuzo.echeloncore.client;

import ekuzo.echeloncore.EchelonCore;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Keeps JourneyMap in Echelon's look while playing. JourneyMap is only reached by reflection (it is optional), and
 * everything here gives up quietly (one warning each) when its internals differ:
 * <ul>
 *   <li>Echelon stays the active UI theme: it is checked every few seconds and set again when something else was
 *       picked (JourneyMap's options screen still lists themes);</li>
 *   <li>the fullscreen map's "UI theme" button ({@code Fullscreen.buttonTheme}) is hidden;</li>
 *   <li>round minimaps are made square ({@code MiniMapProperties.shape}; rectangles are left as they are);</li>
 *   <li>the map's terrain colors become old parchment: JourneyMap colors blocks and biomes from palettes (its default
 *       palette made from the textures, overridden by journeymap/colorpalette.json, the "global" palette). Every
 *       block and biome color of the default palette is copied into the global palette mapped onto ink and parchment
 *       tones (water a muted blue-grey ink), the file is saved and JourneyMap reloads its palettes and remaps the
 *       area around the player. Areas mapped before keep their old colors until JourneyMap maps them again.</li>
 * </ul>
 */
final class EchelonJourneyMap {
    /** Name of the global palette this mod writes; another name means it was not made by Echelon. */
    static final String PALETTE_NAME = "Echelon parchment 1";
    private static final int CHECK_TICKS = 100;
    private static final Set<Screen> HOOKED = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<String> WARNED = new java.util.HashSet<>();
    /** The palette is checked every this many checks (new blocks and biomes JourneyMap met since get parchment too). */
    private static final int PALETTE_EVERY = 6;
    private static Field themeButton;
    private static int ticks, checks;

    private EchelonJourneyMap() { }

    static void register() {
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            ticks = CHECK_TICKS - 40;
            checks = 0;
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.level == null || ++ticks < CHECK_TICKS) return;
            ticks = 0;
            if (EchelonMapLook.themeMade()) EchelonMapLook.forceTheme();
            squareMinimaps();
            if (checks++ % PALETTE_EVERY == 0) parchmentPalette();
        });
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!screen.getClass().getName().equals("journeymap.client.ui.fullscreen.Fullscreen") || !HOOKED.add(screen)) return;
            ScreenEvents.beforeExtract(screen).register((shown, graphics, mouseX, mouseY, delta) -> hideThemeButton(shown));
        });
    }

    /** Hides the fullscreen map's theme button (JourneyMap shows it again whenever it lays out its toolbars). */
    private static void hideThemeButton(Screen fullscreen) {
        try {
            if (themeButton == null) {
                themeButton = fullscreen.getClass().getDeclaredField("buttonTheme");
                themeButton.setAccessible(true);
            }
            Object button = themeButton.get(fullscreen);
            if (button == null) return;
            invoke(button, "setVisible", false);
            invoke(button, "setEnabled", false);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            warnOnce("theme button", exception);
        }
    }

    /** Round minimaps (both of JourneyMap's minimap presets) become square. */
    private static void squareMinimaps() {
        try {
            Object journeyMap = Class.forName("journeymap.client.JourneymapClient").getMethod("getInstance").invoke(null);
            if (journeyMap == null) return;
            Class<?> shapes = Class.forName("journeymap.client.ui.minimap.Shape");
            boolean changed = false;
            for (int id = 1; id <= 2; id++) {
                Object properties = journeyMap.getClass().getMethod("getMiniMapProperties", int.class).invoke(journeyMap, id);
                if (properties == null) continue;
                Object field = properties.getClass().getField("shape").get(properties);
                Object shape = field.getClass().getMethod("get").invoke(field);
                if (shape == null || !((Enum<?>) shape).name().equals("Circle")) continue;
                Object square = enumConstant(shapes, "Square");
                field.getClass().getMethod("set", Object.class).invoke(field, square);
                properties.getClass().getMethod("save").invoke(properties);
                changed = true;
            }
            if (!changed) return;
            Object ui = Class.forName("journeymap.client.ui.UIManager").getField("INSTANCE").get(null);
            Object minimap = ui.getClass().getMethod("getMiniMap").invoke(ui);
            if (minimap != null) minimap.getClass().getMethod("reset").invoke(minimap);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            warnOnce("square minimap", exception);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object enumConstant(Class<?> type, String name) { return Enum.valueOf((Class) type, name); }

    /**
     * Copies JourneyMap's default block and biome colors, mapped onto parchment, into its global palette (only the
     * entries that are not there yet, so it is cheap after the first time), saves it and lets JourneyMap reload
     * when something was added.
     */
    private static void parchmentPalette() {
        try {
            Object manager = Class.forName("journeymap.client.cartography.color.ColorManager").getField("INSTANCE").get(null);
            Object defaults = manager.getClass().getMethod("getDefaultPalette").invoke(manager);
            Object global = manager.getClass().getMethod("getGlobalPalette").invoke(manager);
            if (defaults == null || global == null
                    || !(Boolean) defaults.getClass().getMethod("hasBlockStateColors").invoke(defaults)) return;
            Field nameField = field(global.getClass(), "name");
            String name = (String) nameField.get(global);
            boolean ours = PALETTE_NAME.equals(name);
            Set<Object> before = Collections.newSetFromMap(new IdentityHashMap<>());
            if (ours) {
                before.addAll(blockColors(global));
                before.addAll(biomeColors(global));
            } else {
                // A palette someone else made (or none): Echelon's replaces it.
                global.getClass().getMethod("clear").invoke(global);
            }
            global.getClass().getMethod("copyNonExistingFromPalette", defaults.getClass()).invoke(global, defaults);
            int recolored = 0;
            for (Object color : blockColors(global)) {
                if (before.contains(color)) continue;
                Field hex = field(color.getClass(), "color");
                hex.set(color, recolor((String) hex.get(color), false));
                recolored++;
            }
            for (Object biome : biomeColors(global)) {
                if (before.contains(biome)) continue;
                for (String key : new String[] {"grassColor", "foliageColor", "fogColor"}) {
                    Field hex = field(biome.getClass(), key);
                    hex.set(biome, recolor((String) hex.get(biome), false));
                }
                Field water = field(biome.getClass(), "waterColor");
                water.set(biome, recolor((String) water.get(biome), true));
                recolored++;
            }
            if (recolored == 0 && ours) return;
            nameField.set(global, PALETTE_NAME);
            global.getClass().getMethod("setDirty").invoke(global);
            global.getClass().getMethod("writeToFile").invoke(global);
            manager.getClass().getMethod("loadPalettes").invoke(manager);
            EchelonCore.LOGGER.info("Echelon parchment colors for {} JourneyMap blocks and biomes", recolored);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            warnOnce("parchment palette", exception);
        }
    }

    private static Collection<?> blockColors(Object palette) throws ReflectiveOperationException {
        Object table = field(palette.getClass(), "blockStateTable").get(palette);
        return table == null ? java.util.List.of() : java.util.List.copyOf((Collection<?>) table.getClass().getMethod("values").invoke(table));
    }

    private static Collection<?> biomeColors(Object palette) throws ReflectiveOperationException {
        Object map = field(palette.getClass(), "biomeTable").get(palette);
        return map == null ? java.util.List.of() : java.util.List.copyOf(((Map<?, ?>) map).values());
    }

    /** A palette color ("#rrggbb", as JourneyMap writes them) on parchment; other text is left as it is. */
    static String recolor(String color, boolean water) {
        if (color == null) return null;
        String hex = color.trim();
        if (hex.startsWith("#")) hex = hex.substring(1);
        if (!hex.matches("[0-9a-fA-F]{6}")) return color;
        return String.format(Locale.ROOT, "#%06x", parchment(Integer.parseInt(hex, 16), water));
    }

    /**
     * A terrain color as ink on parchment: by brightness from dark ink brown to light parchment, with a little of the
     * original hue left so grass, sand and stone stay apart; water (and blue colors) a muted blue-grey ink.
     */
    static int parchment(int rgb, boolean water) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        double light = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0;
        light = Math.max(0, Math.min(1, (light - 0.5) * 1.2 + 0.56));
        boolean blue = water || (b > r + 25 && b > g + 5);
        int[] dark = blue ? new int[] {0x3E, 0x4C, 0x55} : new int[] {0x3B, 0x2A, 0x1A};
        int[] bright = blue ? new int[] {0x9C, 0xAA, 0xAC} : new int[] {0xF0, 0xE2, 0xBE};
        double keep = blue ? 0.1 : 0.18;
        int[] out = new int[3];
        int[] original = {r, g, b};
        for (int i = 0; i < 3; i++) {
            double base = dark[i] + (bright[i] - dark[i]) * light;
            out[i] = (int) Math.round(Math.max(0, Math.min(255, base * (1 - keep) + original[i] * keep)));
        }
        return (out[0] << 16) | (out[1] << 8) | out[2];
    }

    private static Field field(Class<?> type, String name) throws NoSuchFieldException {
        for (Class<?> at = type; at != null; at = at.getSuperclass()) {
            try {
                Field field = at.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(type.getName() + "." + name);
    }

    private static void invoke(Object target, String name, boolean value) throws ReflectiveOperationException {
        Method method = target.getClass().getMethod(name, boolean.class);
        method.invoke(target, value);
    }

    private static void warnOnce(String what, Throwable exception) {
        Throwable cause = exception instanceof java.lang.reflect.InvocationTargetException invocation
                && invocation.getCause() != null ? invocation.getCause() : exception;
        if (WARNED.add(what)) EchelonCore.LOGGER.warn("JourneyMap {} not applied: {}", what, cause.toString());
    }
}

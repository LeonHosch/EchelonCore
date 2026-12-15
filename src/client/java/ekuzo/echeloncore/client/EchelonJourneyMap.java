package ekuzo.echeloncore.client;

import ekuzo.echeloncore.EchelonCore;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Cleans up what earlier Echelon versions changed in JourneyMap's own settings. JourneyMap's minimap shape and size and its
 * map colors are the player's again: earlier versions forced a small square minimap and recolored the map as parchment
 * (a global color palette named {@value #PALETTE_NAME} in journeymap/colorpalette.json). That palette file is removed
 * once, so JourneyMap colors the map from the textures again (areas mapped before keep their colors until they are
 * mapped again). A palette someone else made is left alone.
 */
final class EchelonJourneyMap {
    /** Name of the global palette earlier versions wrote. */
    static final String PALETTE_NAME = "Echelon parchment 1";

    private EchelonJourneyMap() { }

    /** Before JourneyMap loads its palettes: drops Echelon's old parchment palette. */
    static void register() {
        Path palette = FabricLoader.getInstance().getGameDir().resolve("journeymap").resolve("colorpalette.json");
        try {
            if (!Files.isRegularFile(palette)) return;
            if (!Files.readString(palette, StandardCharsets.UTF_8).contains("\"" + PALETTE_NAME + "\"")) return;
            Files.delete(palette);
            EchelonCore.LOGGER.info("Removed Echelon's old parchment colors from JourneyMap");
        } catch (IOException | RuntimeException exception) {
            EchelonCore.LOGGER.warn("Could not remove Echelon's old JourneyMap palette: {}", exception.toString());
        }
    }
}

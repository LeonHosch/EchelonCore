package ekuzo.echeloncore.client;

import ekuzo.crazyworldprogression.client.map.JourneyMapToolbar;
import ekuzo.crazyworldprogression.client.map.MapLayers;
import ekuzo.crazyworldprogression.worldboundary.restriction.ClientRestrictions;
import ekuzo.crazyworldprogression.worldboundary.restriction.Restriction;
import ekuzo.echeloncore.EchelonCore;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Echelon's map layers and toolbar look: the veil anomalies (CWP restrictions the player can see) as their own layer
 * "Anomalies" between portals and safe zones, and the fullscreen map's layer toggles as small oak plates with brass
 * edges on a dark oak bar.
 */
final class EchelonMapLayers {
    static final String ANOMALIES = "anomalies";
    private static final Identifier ANOMALY_ICON = EchelonCore.id("textures/map/layer_anomalies.png");
    private static final int ANOMALY_COLOR = 0xB04AD8;
    private static final int OAK_DARK = 0xFF2A1A0E, OAK = 0xFF4A2F18, OAK_LIGHT = 0xFF6B4423;
    private static final int GOLD = 0xFFC9A227, GOLD_DARK = 0xFF7A5E14;

    private EchelonMapLayers() { }

    static void register() {
        MapLayers.register(new MapLayers.Layer(ANOMALIES, Component.translatable("map.echelon-core.layer.anomalies"),
                ANOMALY_ICON, 16, 300, true));
        MapLayers.setFeatures(ANOMALIES, EchelonMapLayers::anomalies);
        JourneyMapToolbar.setStyle(new Toolbar());
    }

    /** Every anomaly the player can see: its footprint, with the rift icon in the middle. */
    private static List<MapLayers.Feature> anomalies() {
        List<MapLayers.Feature> out = new ArrayList<>();
        String name = Component.translatable("map.echelon-core.layer.anomalies").getString();
        for (ClientRestrictions.VisibleRestriction visible : ClientRestrictions.visibleRestrictions()) {
            if (visible.visibility() == Restriction.Visibility.HIDDEN) continue;
            Restriction anomaly = visible.restriction();
            boolean round = anomaly.shape() == Restriction.Shape.CYLINDER || anomaly.shape() == Restriction.Shape.SPHERE;
            out.add(new MapLayers.Feature(anomaly.id().toString(), anomaly.dimension().toString(), round,
                    anomaly.centerX(), anomaly.centerZ(), anomaly.sizeX(), round ? anomaly.sizeX() : anomaly.sizeZ(),
                    ANOMALY_COLOR, name, ANOMALY_ICON, 16));
        }
        return out;
    }

    private static final class Toolbar implements JourneyMapToolbar.Style {
        @Override
        public void plate(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
            graphics.fill(x - 1, y - 1, x + width + 1, y + height + 1, OAK_DARK);
            graphics.fill(x, y, x + width, y + height, OAK);
            graphics.fill(x, y, x + width, y + 1, OAK_LIGHT);
            graphics.outline(x + 1, y + 1, width - 2, height - 2, GOLD_DARK);
            for (int[] stud : new int[][] {{x, y}, {x + width - 3, y}, {x, y + height - 3}, {x + width - 3, y + height - 3}}) {
                graphics.fill(stud[0], stud[1], stud[0] + 3, stud[1] + 3, GOLD_DARK);
                graphics.fill(stud[0] + 1, stud[1] + 1, stud[0] + 2, stud[1] + 2, 0xFFF4E08A);
            }
        }

        @Override
        public void button(GuiGraphicsExtractor graphics, int x, int y, int size, boolean shown, boolean hovered) {
            graphics.fill(x, y, x + size, y + size, shown ? GOLD : hovered ? GOLD_DARK : OAK_DARK);
            graphics.fill(x + 1, y + 1, x + size - 1, y + size - 1, shown ? (hovered ? 0xFFEBDCB2 : 0xFFE0CC98) : hovered ? 0xFF5C3B1E : 0xFF35220F);
            graphics.fill(x + 1, y + 1, x + size - 1, y + 2, shown ? 0xFFF6EBCB : 0xFF4A3018);
            graphics.fill(x + 1, y + size - 2, x + size - 1, y + size - 1, shown ? 0xFFC2A66C : 0xFF1E130A);
        }

        @Override
        public int iconColor(boolean shown, boolean hovered) { return shown ? 0xFFFFFFFF : hovered ? 0xFFA08A70 : 0xFF6A5A48; }
    }
}

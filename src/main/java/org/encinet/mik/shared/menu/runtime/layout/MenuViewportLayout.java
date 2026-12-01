package org.encinet.mik.shared.menu.runtime.layout;

import org.encinet.mik.shared.menu.FloatingMenuFieldOfView;
import org.encinet.mik.shared.menu.FloatingMenuFraming;
import org.encinet.mik.shared.menu.FloatingMenuSpatialFrame;
import org.encinet.mik.shared.menu.MenuScene;
import org.encinet.mik.shared.menu.UiSceneContent;
import org.encinet.mik.shared.menu.ui.UiSize;
import org.encinet.mik.shared.menu.ui.UiFrame;
import org.encinet.mik.shared.menu.ui.UiOverflowException;
import java.util.function.Function;

/** Allocates one finite viewport to the complete page before any component is measured. */
public final class MenuViewportLayout {
    public static final double DEFAULT_DISTANCE = 2.8;
    private static final double DEFAULT_SCALE = 0.25;
    // Tune physical size without changing logical capacity; collision padding and the optional title are separate.
    private static final UiSize WORLD_VIEWPORT = new UiSize(
            MenuScene.DEFAULT_VIEWPORT.width() * (DEFAULT_SCALE * UiSceneContent.WORLD_PER_UI),
            MenuScene.DEFAULT_VIEWPORT.height() * (DEFAULT_SCALE * UiSceneContent.WORLD_PER_UI));

    private MenuViewportLayout() { }

    public static double scale(double interfaceScale) {
        if (!Double.isFinite(interfaceScale) || interfaceScale <= 0)
            throw new IllegalArgumentException("Invalid interface scale");
        return DEFAULT_SCALE * interfaceScale;
    }

    public static double distance(FloatingMenuFieldOfView fov) {
        return Math.max(DEFAULT_DISTANCE,
                WORLD_VIEWPORT.height() / (1.8 * fov.readingFraming().verticalTangent()));
    }

    public static double referenceDistance(FloatingMenuFieldOfView fov, double interfaceScale) {
        return distance(fov) / scale(interfaceScale);
    }

    static UiSize forScene(MenuScene scene, FloatingMenuFieldOfView fov, double interfaceScale) {
        if (scene.spatialFrame() == FloatingMenuSpatialFrame.AROUND_VIEWER) return scene.viewport();
        double scale = scale(interfaceScale);
        return viewport(scene.viewport(), scene.readingFraming(fov), distance(fov), scale, scale);
    }

    record Fit(UiFrame frame, double scale) { }

    /** Reflow and paginate at the preferred size first. Only a complete layout can set the drawing scale. */
    static Fit fit(UiSize preferred, UiSize declared, double scale, Function<UiSize, UiFrame> measure) {
        var viewport = preferred;
        for (int attempt = 0; ; attempt++) {
            try {
                var frame = measure.apply(viewport);
                double expansion = Math.max(1, Math.max(frame.size().width() / preferred.width(),
                        frame.size().height() / preferred.height()));
                return new Fit(frame, scale / expansion);
            } catch (UiOverflowException overflow) {
                if (viewport.equals(declared)) throw overflow;
                // Bound the work on a live redraw and try the author's full allocation on the last pass.
                double factor = attempt == 0 ? 1.25 : 2;
                viewport = attempt >= 2 ? declared : new UiSize(Math.min(declared.width(), viewport.width() * factor),
                        Math.min(declared.height(), viewport.height() * factor));
            }
        }
    }

    public static UiSize viewport(UiSize declared, FloatingMenuFieldOfView fov, double interfaceScale) {
        return viewport(declared, fov, distance(fov), scale(interfaceScale));
    }

    /** Companion windows use the same page envelope at their actual distance and inherited scale. */
    public static UiSize viewport(UiSize declared, FloatingMenuFieldOfView fov, double distance, double scale) {
        return viewport(declared, fov, distance, scale, scale);
    }

    public static UiSize viewport(UiSize declared, FloatingMenuFieldOfView fov, double distance, double scale, double nominalScale) {
        return viewport(declared, fov.readingFraming(), distance, scale, nominalScale);
    }

    private static UiSize viewport(UiSize declared, FloatingMenuFraming framing, double distance, double scale, double nominalScale) {
        double units = scale * UiSceneContent.WORLD_PER_UI;
        double nominalUnits = nominalScale * UiSceneContent.WORLD_PER_UI;
        double width = Math.min(WORLD_VIEWPORT.width() / nominalUnits, 1.8 * distance * framing.horizontalTangent() / units);
        double height = Math.min(WORLD_VIEWPORT.height() / nominalUnits, 1.8 * distance * framing.verticalTangent() / units);
        return new UiSize(Math.min(declared.width(), width), Math.min(declared.height(), height));
    }
}

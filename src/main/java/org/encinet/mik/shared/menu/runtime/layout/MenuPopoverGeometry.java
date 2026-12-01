package org.encinet.mik.shared.menu.runtime.layout;

import org.encinet.mik.shared.menu.runtime.window.MenuWorkspaceSession;

import org.encinet.mik.shared.menu.*;
import org.encinet.mik.shared.menu.ui.*;

/** A separately measured layer; its footprint cannot enlarge or recenter the parent scene. */
public record MenuPopoverGeometry(String sourceId, SceneGeometry content, double relativeScale) {
    public FloatingMenuSize size() {
        double unit = UiSceneContent.WORLD_PER_UI * relativeScale;
        return new FloatingMenuSize(content.frame().size().width() * unit, content.frame().size().height() * unit);
    }

    static MenuPopoverGeometry measure(MenuPopover popover, SceneGeometry parent, double typography,
                                       FloatingMenuFieldOfView fov, UiThemeColors theme, MenuReadingParameters reading,
                                       MenuTextMeasurementCache measurements) {
        if (popover == null) return null;
        var sources = parent.frame().elements().stream().filter(element -> element.node().key().equals(popover.source()))
                .filter(element -> popover.sourceScope() == null || MenuWorkspaceSession.segment(element.path(), popover.sourceScope())).toList();
        if (sources.isEmpty()) return null;
        if (sources.size() != 1) throw new IllegalArgumentException("Ambiguous popover source: " + popover.source());
        String source = sources.getFirst().path();
        var pose = parent.poses().get(source);
        if (pose == null) return null;
        var viewport = reading.viewport(parent.definition().viewport(), pose);
        var scene = MenuScene.screen("$popover").viewport(parent.definition().viewport()).content(popover.contentTree()).build();
        var content = SceneGeometry.measureFitted(scene, typography, fov, parent.layoutScale(), theme, measurements, viewport);
        return new MenuPopoverGeometry(source, content, content.layoutScale() / parent.layoutScale());
    }
}

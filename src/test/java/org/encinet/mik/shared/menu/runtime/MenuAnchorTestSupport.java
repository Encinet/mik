package org.encinet.mik.shared.menu.runtime;

import org.encinet.mik.shared.menu.runtime.space.FloatingMenuAnchorResolver;

import org.bukkit.Location;
import org.bukkit.util.Vector;
import org.encinet.mik.shared.menu.FloatingMenuFieldOfView;

/** Pure reference and collision passes; the presentation applies viewing comfort before publication. */
public final class MenuAnchorTestSupport {
    private MenuAnchorTestSupport() { }

    public static FloatingMenuAnchorResolver.Anchor front(Location eye, Vector forward, FloatingMenuAnchorResolver.SceneBounds bounds) {
        return front(eye, forward, bounds, 1, FloatingMenuFieldOfView.DEFAULT);
    }

    public static FloatingMenuAnchorResolver.Anchor front(Location eye, Vector forward, FloatingMenuAnchorResolver.SceneBounds bounds,
                                                   double scale) {
        return front(eye, forward, bounds, scale, FloatingMenuFieldOfView.DEFAULT);
    }

    public static FloatingMenuAnchorResolver.Anchor front(Location eye, Vector forward, FloatingMenuAnchorResolver.SceneBounds bounds,
                                                   double scale, FloatingMenuFieldOfView fov) {
        return fit(eye, forward, bounds, scale, fov, false);
    }

    public static FloatingMenuAnchorResolver.Anchor arc(Location eye, Vector forward, double scale, FloatingMenuAnchorResolver.SceneBounds bounds) {
        return arc(eye, forward, scale, bounds, FloatingMenuFieldOfView.DEFAULT);
    }

    public static FloatingMenuAnchorResolver.Anchor arc(Location eye, Vector forward, double scale, FloatingMenuAnchorResolver.SceneBounds bounds,
                                                 FloatingMenuFieldOfView fov) {
        return fit(eye, forward, bounds, scale, fov, true);
    }

    private static FloatingMenuAnchorResolver.Anchor fit(Location eye, Vector forward, FloatingMenuAnchorResolver.SceneBounds bounds,
                                                         double scale, FloatingMenuFieldOfView fov, boolean arc) {
        var reading = FloatingMenuAnchorResolver.frontReading(bounds, scale, fov, fov.readingFraming(), arc);
        return FloatingMenuAnchorResolver.fit(eye, reading.at(eye, forward), bounds);
    }
}

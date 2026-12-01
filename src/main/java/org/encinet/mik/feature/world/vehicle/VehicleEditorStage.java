package org.encinet.mik.feature.world.vehicle;

import org.bukkit.Location;

/** Presentation transform only; authored geometry and physics keep their actual units. */
record VehicleEditorStage(Location pivot, VehicleVector localPivot, double scale) {
    VehicleEditorStage {
        pivot = pivot.clone();
        if (!Double.isFinite(scale) || scale < 0.02 || scale > 2) throw new IllegalArgumentException("Preview scale must be between 0.02 and 2");
    }
    @Override public Location pivot() { return pivot.clone(); }
    static VehicleEditorStage fit(VehicleModelDraft draft, Location viewer) {
        var half = draft.previewBounds().halfSize();
        double scale = Math.clamp(2.8 / (2 * Math.max(half.coordinateX(), Math.max(half.coordinateY(), half.coordinateZ()))), 0.02, 0.6);
        return place(draft, viewer, scale);
    }
    static VehicleEditorStage place(VehicleModelDraft draft, Location viewer, double scale) {
        var forward = new VehicleVector(0, 0, 3.5).rotate(VehicleModel.orientation(viewer.getYaw()));
        Location center = viewer.clone().add(forward.coordinateX(), 1.4, forward.coordinateZ());
        return new VehicleEditorStage(VehicleEditorGeometry.anchored(center, draft.frameTurns()),
                VehicleEditorFacing.rebase(draft.previewBounds().center(), -draft.frameTurns()), scale);
    }
    VehicleEditorStage withScale(VehicleModelDraft draft, double nextScale) {
        var center = draft.previewBounds().center();
        Location next = world(draft, center);
        next.setYaw(pivot.getYaw());
        return new VehicleEditorStage(next, VehicleEditorFacing.rebase(center, -draft.frameTurns()), nextScale);
    }
    Location oriented(VehicleModelDraft draft) {
        Location result = VehicleEditorGeometry.oriented(pivot, draft.frameTurns());
        return VehicleEditorGeometry.world(result, draft.rotation().toBody(VehicleEditorFacing.rebase(localPivot, draft.frameTurns())).multiply(-scale));
    }
    VehicleVector local(VehicleModelDraft draft, Location point) { return draft.rotation().toModel(VehicleEditorGeometry.local(oriented(draft), point).multiply(1 / scale)); }
    Location world(VehicleModelDraft draft, VehicleVector point) { return VehicleEditorGeometry.world(oriented(draft), draft.rotation().toBody(point).multiply(scale)); }
}

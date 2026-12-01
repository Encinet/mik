package org.encinet.mik.feature.world.vehicle;

import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.entity.ArmorStand;

/** A full-size, stationary model around a movable seat. Only accepting the fit edits the draft. */
final class VehicleSeatFitting {
    final VehicleModelDraft draft;
    final long revision;
    final int index;
    final boolean adding;
    final ArmorStand host;
    final Location origin;
    private VehicleVector position;
    private VehicleVector held = VehicleVector.ZERO;
    private long repeatAt;

    VehicleSeatFitting(VehicleModelDraft draft, int index, ArmorStand host, Location feet, VehicleVector position) {
        this.draft = draft;
        revision = draft.revision();
        this.index = index;
        adding = index == draft.count("seats");
        this.host = host;
        this.position = position;
        origin = VehicleEditorGeometry.world(feet, draft.rotation().toBody(position).multiply(-1));
        origin.setPitch(0);
    }

    VehicleVector position() { return position; }
    boolean current(VehicleModelDraft current) { return draft == current && revision == draft.revision(); }

    VehicleVector movement(Input input, long tick) {
        VehicleVector direction = new VehicleVector((input.isLeft() ? 1 : 0) - (input.isRight() ? 1 : 0),
                input.isJump() ? 1 : 0, (input.isForward() ? 1 : 0) - (input.isBackward() ? 1 : 0));
        if (!direction.equals(held)) {
            held = direction;
            repeatAt = tick + 8;
        } else if (tick < repeatAt || direction.equals(VehicleVector.ZERO)) return VehicleVector.ZERO;
        else repeatAt = tick + 4;
        return direction;
    }

    boolean move(VehicleVector offset) {
        VehicleVector next = position.add(draft.rotation().toModel(offset));
        Location point = VehicleEditorGeometry.world(origin, draft.rotation().toBody(next));
        var world = point.getWorld();
        if (next.length() > 24 || point.getY() < world.getMinHeight() || point.getY() + 2 >= world.getMaxHeight()
                || !world.isChunkLoaded(point.getBlockX() >> 4, point.getBlockZ() >> 4)
                || !world.getWorldBorder().isInside(point) || !world.getBlockAt(point).isPassable()
                || !world.getBlockAt(point.clone().add(0, 1, 0)).isPassable()) return false;
        VehicleSeatMover.move(host, point);
        position = next;
        return true;
    }

    void apply() {
        if (adding) draft.seat("add", -1, position, false);
        else draft.position("seats", index, false, position);
    }
}

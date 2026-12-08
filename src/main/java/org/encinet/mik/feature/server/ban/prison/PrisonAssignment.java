package org.encinet.mik.feature.server.ban.prison;

import org.encinet.mik.feature.server.ban.BanRecord;
import org.encinet.mik.feature.server.ban.BanSeverity;
import org.encinet.mik.feature.world.plot.Plot;
import org.encinet.mik.feature.world.plot.PlotPrisons.Region;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

record PrisonAssignment(BanRecord ban, Plot plot, Plot cell) {
    /** Older sentences pick first, so a new ban never takes a cell away from an existing inmate. */
    private static final Comparator<BanRecord> BY_AGE = Comparator
            .comparing(BanRecord::createdAt)
            .thenComparingLong(BanRecord::id);

    /**
     * Places each active sentence in its own cell: one inmate per cell, cells are the capacity.
     * An account whose sentence finds no free cell in any loaded prison is left unplaced, so the
     * ban is enforced without a cell instead of sharing a room.
     */
    static Map<UUID, PrisonAssignment> place(List<BanRecord> bans, List<Region> prisons, Predicate<UUID> loaded) {
        List<Region> candidates = prisons.stream().filter(region -> loaded.test(region.plot().world())).toList();
        if (candidates.isEmpty()) return Map.of();
        Set<UUID> taken = new HashSet<>();
        Map<UUID, PrisonAssignment> placed = new HashMap<>();
        for (BanRecord ban : bans.stream().filter(ban -> ban.playerUuid() != null).sorted(BY_AGE).toList()) {
            if (placed.containsKey(ban.playerUuid())) continue;
            Allocation allocation = allocate(ban.playerUuid(), candidates, taken);
            if (allocation == null) continue;
            placed.put(ban.playerUuid(), new PrisonAssignment(ban, allocation.region().plot(), allocation.cell()));
            taken.add(allocation.cell().id());
        }
        return Map.copyOf(placed);
    }

    private static Allocation allocate(UUID player, List<Region> prisons, Set<UUID> taken) {
        List<ScoredRegion> ranked = new ArrayList<>(prisons.size());
        for (Region region : prisons) ranked.add(new ScoredRegion(score(player, region.plot().id()), region));
        ranked.sort((left, right) -> compare(left.region().plot().id(), left.score(),
                right.region().plot().id(), right.score()));
        for (ScoredRegion candidate : ranked) {
            Plot cell = freeCell(player, candidate.region(), taken);
            if (cell != null) return new Allocation(candidate.region(), cell);
        }
        return null;
    }

    private static Plot freeCell(UUID player, Region region, Set<UUID> taken) {
        if (region.cells().isEmpty()) return taken.contains(region.plot().id()) ? null : region.plot();
        Plot best = null;
        long bestScore = 0;
        for (Plot candidate : region.cells()) {
            if (taken.contains(candidate.id())) continue;
            long score = score(player, candidate.id());
            if (best == null || compare(candidate.id(), score, best.id(), bestScore) < 0) {
                best = candidate;
                bestScore = score;
            }
        }
        return best;
    }

    private record ScoredRegion(long score, Region region) { }

    private record Allocation(Region region, Plot cell) { }

    /** Preference order of hashed scores; the id tiebreak keeps catalog order out of the result. */
    private static int compare(UUID id, long score, UUID other, long otherScore) {
        int order = Long.compareUnsigned(otherScore, score);
        return order != 0 ? order : id.compareTo(other);
    }

    private static long score(UUID player, UUID candidate) {
        long upper = mix(player.getMostSignificantBits() ^ candidate.getMostSignificantBits());
        long lower = mix(player.getLeastSignificantBits() ^ candidate.getLeastSignificantBits());
        return mix(upper ^ Long.rotateLeft(lower, 29));
    }

    private static long mix(long value) {
        long mixed = (value ^ (value >>> 30)) * 0xbf58476d1ce4e5b9L;
        mixed = (mixed ^ (mixed >>> 27)) * 0x94d049bb133111ebL;
        return mixed ^ (mixed >>> 31);
    }

    boolean sameRoom(PrisonAssignment other) {
        return other != null && cell.id().equals(other.cell.id()) && cell.world().equals(other.cell.world())
                && cell.cells() == other.cell.cells();
    }

    UUID playerId() { return ban.playerUuid(); }

    String playerName() {
        return ban.playerName() == null || ban.playerName().isBlank() ? playerId().toString() : ban.playerName();
    }

    String reason() { return BanSeverity.userReason(ban.reason()); }

    boolean isPermanent() { return ban.expiresAt() == null; }
}

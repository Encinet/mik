package org.encinet.mik.feature.server.ban.prison;

import org.encinet.mik.feature.server.ban.BanRecord;
import org.encinet.mik.feature.world.plot.Plot;
import org.encinet.mik.feature.world.plot.PlotGeometry.Cell;
import org.encinet.mik.feature.world.plot.PlotPrisons.Region;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class PrisonAssignmentTest {
    private static final UUID WORLD = new UUID(3, 5);
    private static final Plot FIRST = plot(2, WORLD, null, "First");
    private static final Plot SECOND = plot(3, WORLD, null, "Second");

    @Test
    void givesEachSentenceItsOwnCellAndLeavesTheOverflowUnplaced() {
        List<Region> prisons = List.of(region(FIRST, cell(10), cell(11), cell(12)));
        List<BanRecord> bans = bans(4);
        Map<UUID, PrisonAssignment> placed = PrisonAssignment.place(bans, prisons, _ -> true);

        assertEquals(3, placed.size());
        assertEquals(3, placed.values().stream().map(inmate -> inmate.cell().id()).distinct().count());
        assertEquals(Set.of(bans.get(3).playerUuid()), unplaced(bans, placed));
        assertTrue(placed.values().stream().allMatch(inmate -> inmate.plot().equals(FIRST)));
    }

    @Test
    void aPrisonWithoutCellsHoldsASingleInmate() {
        Map<UUID, PrisonAssignment> placed = PrisonAssignment.place(bans(2), List.of(region(FIRST)), _ -> true);

        assertEquals(1, placed.size());
        assertEquals(FIRST, placed.values().iterator().next().cell());
    }

    @Test
    void anotherPrisonIsUsedBeforeASentenceIsLeftUnplaced() {
        Plot left = plot(4, WORLD, null, "Left");
        Plot right = plot(5, WORLD, null, "Right");
        List<Region> prisons = List.of(region(left, cell(20)), region(right, cell(21)));

        Map<UUID, PrisonAssignment> placed = PrisonAssignment.place(bans(2), prisons, _ -> true);

        assertEquals(2, placed.size());
        assertEquals(Set.of(left.id(), right.id()),
                placed.values().stream().map(inmate -> inmate.plot().id()).collect(Collectors.toSet()));
    }

    @Test
    void aLaterSentenceNeverMovesAnExistingInmate() {
        List<Region> prisons = List.of(region(FIRST, cell(10), cell(11), cell(12)));
        List<BanRecord> first = bans(2);
        Map<UUID, PrisonAssignment> before = PrisonAssignment.place(first, prisons, _ -> true);

        List<BanRecord> extended = new ArrayList<>(first);
        extended.add(ban(new UUID(1, 9), 9));
        Map<UUID, PrisonAssignment> after = PrisonAssignment.place(extended, prisons, _ -> true);

        for (BanRecord ban : first)
            assertEquals(before.get(ban.playerUuid()).cell(), after.get(ban.playerUuid()).cell());
        assertEquals(3, after.size());
    }

    @Test
    void catalogOrderDoesNotEnterTheScore() {
        List<Region> prisons = List.of(region(FIRST, cell(10), cell(11)), region(SECOND, cell(12)));

        for (BanRecord ban : bans(3)) {
            var forward = PrisonAssignment.place(List.of(ban), prisons, _ -> true).get(ban.playerUuid());
            var reversed = PrisonAssignment.place(List.of(ban), prisons.reversed(), _ -> true).get(ban.playerUuid());
            assertEquals(forward, reversed);
        }
    }

    @Test
    void renamingAPrisonKeepsTheSameCells() {
        List<Region> before = List.of(region(FIRST, cell(10), cell(11)));
        Plot renamed = new Plot(FIRST.id(), WORLD, FIRST.owner(), "Renamed", FIRST.createdAt(),
                FIRST.cells(), FIRST.members(), FIRST.flags(), null);
        List<Region> after = List.of(region(renamed, cell(10), cell(11)));

        for (BanRecord ban : bans(2)) {
            assertEquals(PrisonAssignment.place(List.of(ban), before, _ -> true).get(ban.playerUuid()).cell().id(),
                    PrisonAssignment.place(List.of(ban), after, _ -> true).get(ban.playerUuid()).cell().id());
        }
    }

    @Test
    void onlyLoadedWorldsOfferCells() {
        Plot elsewhere = plot(6, new UUID(3, 10), null, "Elsewhere");
        List<Region> prisons = List.of(region(elsewhere, cell(30)), region(FIRST, cell(10)));
        List<BanRecord> bans = bans(1);

        assertEquals(FIRST, PrisonAssignment.place(bans, prisons, WORLD::equals)
                .get(bans.getFirst().playerUuid()).plot());
        assertTrue(PrisonAssignment.place(bans, prisons, _ -> false).isEmpty());
    }

    @Test
    void theSameRoomSurvivesABanRecordUpdate() {
        var ban = ban(new UUID(1, 4), 4);
        var original = PrisonAssignment.place(List.of(ban), List.of(region(FIRST)), _ -> true)
                .get(ban.playerUuid());
        var updated = new PrisonAssignment(ban(new UUID(1, 4), 4), original.plot(), original.cell());

        assertTrue(original.sameRoom(updated));
    }

    @Test
    void duplicateActiveRecordsForOneAccountStillTakeOneCell() {
        UUID repeated = new UUID(1, 4);
        BanRecord newest = ban(repeated, 5);
        List<BanRecord> bans = List.of(ban(repeated, 0), newest, ban(new UUID(1, 5), 2));

        Map<UUID, PrisonAssignment> placed = PrisonAssignment.place(bans,
                List.of(region(FIRST, cell(10), cell(11))), _ -> true);

        assertEquals(2, placed.size());
        assertNotSame(newest, placed.get(repeated).ban());
        assertNotNull(placed.get(new UUID(1, 5)));
    }

    private static Set<UUID> unplaced(List<BanRecord> bans, Map<UUID, PrisonAssignment> placed) {
        Set<UUID> missing = new HashSet<>();
        for (BanRecord ban : bans) {
            if (!placed.containsKey(ban.playerUuid())) missing.add(ban.playerUuid());
        }
        return missing;
    }

    private static List<BanRecord> bans(int count) {
        List<BanRecord> records = new ArrayList<>();
        for (int i = 0; i < count; i++) records.add(ban(new UUID(1, i), i));
        return records;
    }

    private static Region region(Plot plot, Plot... cells) { return new Region(plot, List.of(cells)); }

    private static Plot cell(long id) { return plot(id, WORLD, FIRST.id(), "Cell " + id); }

    private static Plot plot(long id, UUID world, UUID parent, String name) {
        return new Plot(new UUID(2, id), world, new UUID(7, 0), name, 0,
                Set.of(Cell.at((int) id * 4, 64, 0)), Map.of(), Map.of(), parent);
    }

    private static BanRecord ban(UUID id, long order) {
        Instant at = Instant.EPOCH.plusSeconds(order);
        return new BanRecord(order, id, "Jailed", "jailed", "reason", "Admin", at, at, null, null,
                BanRecord.Origin.MIK);
    }
}

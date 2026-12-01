package org.encinet.mik.feature.entertainment.music.application;

import org.encinet.mik.feature.entertainment.music.MusicTestTracks;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.encinet.mik.feature.entertainment.music.catalog.*;
import org.encinet.mik.feature.entertainment.music.disc.MusicDiscResolver;
import org.encinet.mik.feature.entertainment.music.gateway.MusicMedia;
import org.encinet.mik.feature.entertainment.music.device.DeviceTarget;
import org.encinet.mik.feature.entertainment.music.device.JukeboxExperienceMode;
import org.encinet.mik.feature.entertainment.music.device.JukeboxSettingsStore;
import org.encinet.mik.feature.entertainment.music.device.MusicDevice;
import org.encinet.mik.feature.entertainment.music.jukebox.JukeboxPlaybackService;
import org.encinet.mik.feature.entertainment.music.jukebox.JukeboxPlaybackService.OutputLoss;
import org.encinet.mik.feature.entertainment.music.jukebox.JukeboxPlaybackSnapshot;
import org.encinet.mik.feature.entertainment.music.jukebox.PlaybackOrigin;
import org.encinet.mik.feature.entertainment.music.jukebox.PlaybackStatus;
import org.encinet.mik.feature.entertainment.music.playback.*;
import org.encinet.mik.feature.entertainment.music.storage.*;
import org.encinet.mik.protocol.music.MusicFailure;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MusicGroupDiscPlaybackTest {
    @TempDir Path directory;
    final UUID group = UUID.randomUUID(), worldId = UUID.randomUUID();
    final Player player = mock(Player.class);
    final World world = mock(World.class);
    final MusicDeviceRegistry registry = mock(MusicDeviceRegistry.class);
    final JukeboxPlaybackService backend = mock(JukeboxPlaybackService.class);
    final MusicDiscResolver discs = mock(MusicDiscResolver.class);
    final JukeboxSettingsStore settings = mock(JukeboxSettingsStore.class);
    final List<MusicDevice> members = new ArrayList<>();
    final List<Jukebox> boxes = new ArrayList<>();
    final Map<Block,MusicTrack> playing = new HashMap<>();
    final BlockingQueue<Runnable> mainJobs = new LinkedBlockingQueue<>();
    final MusicMainThread main = new MusicMainThread(mainJobs::add);
    MusicStore store;
    MusicPlaybackController controller;
    JukeboxPlaybackService.CompletionListener completion;
    org.mockito.MockedStatic<Bukkit> bukkit;

    @BeforeEach void open() {
        bukkit = mockStatic(Bukkit.class); bukkit.when(Bukkit::isPrimaryThread).thenReturn(true);
        var plugin = mock(JavaPlugin.class); when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        when(world.getUID()).thenReturn(worldId);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        for (int i=0;i<2;i++) {
            var member = new MusicDevice(UUID.randomUUID(),worldId,"world",i*40,64,0,"Speaker "+i,100,64,group,0);
            members.add(member);
            var block = mock(Block.class); var box = mock(Jukebox.class); boxes.add(box);
            var at = new Location(world,member.x(),64,0);
            var data = mock(PersistentDataContainer.class);
            when(data.get(new NamespacedKey("mik","music_device_id"),PersistentDataType.STRING)).thenReturn(member.id().toString());
            when(box.getPersistentDataContainer()).thenReturn(data);
            when(box.getLocation()).thenReturn(at); when(box.getBlock()).thenReturn(block);
            when(block.getState()).thenReturn(box); when(block.getLocation()).thenReturn(at);
            when(world.getBlockAt(at)).thenReturn(block);
            when(registry.location(member)).thenReturn(at); when(registry.block(member)).thenReturn(box);
            when(settings.readExperienceMode(box)).thenReturn(JukeboxExperienceMode.MUSIC);
        }
        when(Bukkit.getOnlinePlayers()).thenReturn(List.of());
        var target = new DeviceTarget(group,"Room",members);
        when(registry.target(group)).thenReturn(target); when(registry.playbackTarget(group)).thenReturn(target);
        doAnswer(call -> { completion = call.getArgument(0); return null; }).when(backend).setCompletionListener(any());
        when(backend.playRecordOutput(any(),any(),any(),any(),anyBoolean(),any())).thenAnswer(call -> {
            playing.put(call.<Jukebox>getArgument(1).getBlock(),call.getArgument(2)); return true;
        });
        when(backend.playProgram(any(),any(),any(),any(),any())).thenAnswer(call -> {
            playing.put(call.<Jukebox>getArgument(1).getBlock(),call.getArgument(2)); return true;
        });
        when(backend.isPlaying(any())).thenAnswer(call -> playing.containsKey(call.getArgument(0)));
        when(backend.snapshot(any())).thenAnswer(call -> new JukeboxPlaybackSnapshot(
                playing.containsKey(call.getArgument(0)) ? PlaybackStatus.PLAYING : PlaybackStatus.STOPPED,12000));
        doAnswer(call -> { playing.remove(call.getArgument(0)); return null; }).when(backend).stop(any());
        store = new MusicStore(); store.open(directory.resolve("music.sqlite")).join();
        store.transact(editor -> {
            members.forEach(device -> editor.devices.put(device.id(),device));
            editor.groups.put(group,new MusicState.Group(group,"Room",members.stream().map(MusicDevice::id).toList(),Map.of(),100,0));
            editor.tracks.put(MusicTestTracks.id("queued"),StoredTrack.of(track("queued")));
            editor.programs.put(group,PlaybackProgram.empty().submit(List.of(QueueEntry.create(MusicTestTracks.id("queued"),player.getUniqueId())),PlaybackProgram.Submission.INSERT));
            return null;
        }).join();
        controller = new MusicPlaybackController(plugin,store,backend,settings,registry,main,discs);
    }
    @AfterEach void close() {
        try { controller.close(); main.close(); store.close(); } finally { bukkit.close(); }
    }
    MusicTrack insert(int source, boolean vanilla) {
        var track = new MusicTrack(vanilla ? "record:minecraft:cat" : MusicTestTracks.id("song"),
                new TrackDetails("Song",null,null, Duration.ofMinutes(3)),
                vanilla ? new TrackTarget.NativeRecord("minecraft:music_disc.cat") : MusicTestTracks.target("song"));
        var item = mock(ItemStack.class);
        when(boxes.get(source).getRecord()).thenReturn(item); when(boxes.get(source).hasRecord()).thenReturn(true);
        when(discs.resolve(item)).thenReturn(track);
        assertTrue(controller.playInsertedDisc(player,boxes.get(source),PlaybackOrigin.PLAYER));
        return track;
    }
    @ParameterizedTest @ValueSource(booleans={false,true})
    void eitherMemberStartsTheWholeGroupWithOnePhysicalSourceAndLeavesTheQueueIntact(boolean vanilla) {
        var before = controller.program(group);
        var track = insert(1,vanilla);
        var clock = org.mockito.ArgumentCaptor.forClass(JukeboxPlaybackService.ProgramPlayback.class);
        verify(backend).playRecordOutput(eq(player),eq(boxes.get(1)),eq(track),clock.capture(),eq(true),eq(PlaybackOrigin.PLAYER));
        verify(backend).playRecordOutput(eq(player),eq(boxes.get(0)),eq(track),eq(clock.getValue()),eq(false),eq(PlaybackOrigin.AUTOMATIC));
        var snapshot = controller.snapshot(group);
        assertEquals(track,snapshot.track()); assertNull(snapshot.entry()); assertNotNull(snapshot.generation());
        assertEquals(before,controller.program(group));
        completion.ended(boxes.get(0).getLocation(),members.getFirst().id(),track,null);
        assertTrue(playing.isEmpty()); assertEquals(before,controller.program(group));
    }
    @Test void takingTheDiscOutThroughAnEmptyMemberStopsEveryOutput() {
        insert(1,false);
        assertFalse(boxes.getFirst().hasRecord());
        assertTrue(controller.ejectInsertedDisc(player,boxes.getFirst()));
        assertTrue(playing.isEmpty());
        verify(backend).stopAndEject(boxes.get(1).getBlock());
        assertFalse(boxes.getFirst().hasRecord());
    }
    @Test void stoppingAPhysicalRecordPreservesThePreviousDigitalCheckpoint() {
        var current = controller.program(group).current();
        var saved = new MusicState.Checkpoint(current.id(),40000,true,1,"12345678901234567890123456789012");
        store.transact(editor -> { editor.checkpoints.put(group,saved); return null; }).join();
        insert(0,true);
        controller.control(player,group,MusicPlaybackController.Action.STOP).join();
        assertEquals(saved,store.snapshot().checkpoints().get(group));
    }
    @Test void deniedGroupAuthorizationDoesNotStopTheCurrentPlaybackOrAcceptTheInsertedItem() {
        insert(0,false); var before = new HashMap<>(playing);
        doThrow(new MusicProblem(MusicProblem.Code.FORBIDDEN)).when(registry).authorize(eq(player),any());
        assertThrows(MusicProblem.class,() -> controller.playInsertedDisc(player,boxes.get(1),PlaybackOrigin.PLAYER));
        assertEquals(before,playing);
    }
    @Test void removingTheSourceRecordStopsFollowersAndDoesNotAdvanceTheSavedProgram() {
        insert(0,false); var before = controller.program(group);
        when(boxes.getFirst().hasRecord()).thenReturn(false);
        controller.recordRemoved(boxes.getFirst());
        assertTrue(playing.isEmpty()); assertEquals(before,controller.program(group));
    }
    @Test void losingTheSourceRecordByCommandStopsFollowersAndPreservesTheDeviceAndSavedProgram() {
        var program = controller.program(group);
        insert(0, false);
        loseOutput(0, OutputLoss.RECORD_CHANGED);
        assertTrue(playing.isEmpty());
        assertEquals(program, controller.program(group));
        assertEquals(members.getFirst(), store.snapshot().devices().get(members.getFirst().id()));
    }

    @Test void replacingThePhysicalSourceKeepsANewJukeboxAtTheSameCoordinatesPlaying() {
        var original = members.getFirst();
        var replacement = new MusicDevice(UUID.randomUUID(), worldId, "world", original.x(), original.y(),
                original.z(), "Replacement", 100, 64, null, 0);
        store.transact(editor -> { editor.devices.put(replacement.id(), replacement); return null; }).join();
        var previous = insert(0, true);
        var newSong = track("new-disc");
        var source = boxes.getFirst();
        playing.put(source.getBlock(), newSong);

        completion.ended(source.getLocation(), replacement.id(), previous, null);
        controller.outputInvalidated(boxes.getLast().getLocation(), original.id(), OutputLoss.REPLACED);
        assertEquals(previous, playing.get(boxes.getLast().getBlock()));
        controller.outputInvalidated(source.getLocation(), original.id(), OutputLoss.REPLACED);
        store.transact(_ -> null).join();
        assertEquals(Map.of(source.getBlock(), newSong), playing);
        assertFalse(store.snapshot().devices().containsKey(original.id()));
        assertEquals(replacement, store.snapshot().devices().get(replacement.id()));
        assertEquals(List.of(members.getLast().id()), store.snapshot().groups().get(group).members());
    }

    @Test void removingTheMemberHoldingTheRecordStopsTheGroupBeforeItsSourceBecomesIndependent() {
        insert(0,false);
        controller.departed(members.getFirst());
        assertTrue(playing.isEmpty());
        controller.loaded(boxes.get(1));
        assertTrue(playing.isEmpty());
    }
    @ParameterizedTest @ValueSource(ints={0,1})
    void reloadingAVanillaMemberDoesNotRestartTheHealthyOutput(int source) {
        var track = insert(source,true); var previous = controller.snapshot(group).generation();
        loseOutput(1, OutputLoss.UNLOADED);
        controller.loaded(boxes.get(1));
        var next = controller.snapshot(group);
        assertEquals(track,next.track()); assertEquals(previous,next.generation());
        verify(backend).playRecordOutput(any(),eq(boxes.getFirst()),any(),any(),anyBoolean(),any());
    }

    @Test void submittingANewSongReplacesThePhysicalRecordAcrossTheGroupWithoutEjectingItems() throws Exception {
        insert(0,false);
        var replacement = track("replacement");
        finish(controller.submit(player,new MusicSubmission(player.getUniqueId(),group,List.of(replacement),PlaybackProgram.Submission.INSERT)));
        assertEquals(replacement,controller.snapshot(group).track());
        assertEquals(2,playing.size());
        for (var box : boxes) verify(backend).playProgram(eq(player),eq(box),eq(replacement),any(),any());
        verify(backend,never()).stopAndEject(any());
    }

    @Test void naturalProgressionReplacesThePreviousRecordInsteadOfRejectingOccupiedSlots() throws Exception {
        var first = track("first"); var next = track("next");
        store.transact(editor -> {
            for (var song : List.of(first,next)) editor.tracks.put(song.id(),StoredTrack.of(song));
            editor.programs.put(group,PlaybackProgram.empty().submit(List.of(QueueEntry.create(first.id(),player.getUniqueId()),
                    QueueEntry.create(next.id(),player.getUniqueId())),PlaybackProgram.Submission.APPEND));
            return null;
        }).join();
        for (var box : boxes) when(box.hasRecord()).thenReturn(true);
        finish(controller.control(player,group,MusicPlaybackController.Action.RESUME));
        completion.ended(boxes.getFirst().getLocation(),members.getFirst().id(),first,null);
        runMain();
        assertEquals(next,controller.snapshot(group).track());
        for (var box : boxes) verify(backend).playProgram(isNull(),eq(box),eq(next),any(),any());
        verify(backend,never()).stopAndEject(any());
    }

    @Test void aReloadedMemberWithAnOldRecordRejoinsTheDigitalProgram() throws Exception {
        finish(controller.control(player,group,MusicPlaybackController.Action.RESUME));
        loseOutput(1, OutputLoss.UNLOADED);
        when(boxes.get(1).hasRecord()).thenReturn(true);
        controller.loaded(boxes.get(1));
        assertEquals(2,playing.size());
        verify(backend,times(2)).playProgram(any(),eq(boxes.get(1)),any(),any(),any());
    }

    @Test void destroyingAnActiveGroupDoesNotBlockPlaybackOnAnotherDevice() throws Exception {
        var persisted = new MusicDeviceRegistry(store, settings, (_, _) -> true, _ -> world);
        when(registry.target(any(UUID.class))).thenAnswer(call -> persisted.target(call.getArgument(0)));
        when(registry.playbackTarget(any(UUID.class))).thenAnswer(call -> persisted.playbackTarget(call.getArgument(0)));
        finish(controller.control(player, group, MusicPlaybackController.Action.RESUME));

        loseOutput(0, OutputLoss.REPLACED);
        var replacement = new MusicDevice(UUID.randomUUID(), worldId, "world", 0, 64, 0,
                "New speaker", 100, 64, null, 0);
        when(registry.block(replacement)).thenReturn(boxes.getFirst());
        store.transact(editor -> {
            editor.devices.put(replacement.id(), replacement);
            return null;
        }).join();
        assertEquals(List.of(members.getLast().id()), store.snapshot().groups().get(group).members());
        assertEquals(track("queued"), playing.get(boxes.getLast().getBlock()));
        var next = track("next");
        var request = new MusicSubmission(player.getUniqueId(), replacement.id(), List.of(next), PlaybackProgram.Submission.INSERT);
        assertEquals(MusicProblem.Code.OVERLAP,
                assertThrows(MusicProblem.class, () -> controller.submit(player, request)).code());

        loseOutput(1, OutputLoss.REPLACED);
        store.transact(_ -> null).join();
        assertFalse(store.snapshot().groups().containsKey(group));

        finish(controller.submit(player, request));
        assertEquals(Map.of(boxes.getFirst().getBlock(), next), playing);
        assertTrue(controller.outputFailures(group).isEmpty());
    }

    @Test void rejectedPlaybackAndRetryReportTheOutputFailureInsteadOfCallingTheDeviceOffline() throws Exception {
        doReturn(false).when(backend).playProgram(any(),any(),any(),any(),any());
        var result = controller.control(player,group,MusicPlaybackController.Action.RESUME);
        var error = assertThrows(CompletionException.class,() -> finish(result));
        assertEquals(MusicProblem.Code.UNAVAILABLE,MusicProblem.code(error));
        assertEquals(MusicProblem.Code.UNAVAILABLE,assertThrows(MusicProblem.class,() -> controller.retryOutputs(player,group)).code());
    }

    @Test void versionLossNeverRetriesCurrentUntilTheSameQueueEntryIsExplicitlyRestarted() throws Exception {
        var entry = controller.program(group).current();
        String pinned = "b".repeat(32);
        store.transact(editor -> {
            editor.checkpoints.put(group, new MusicState.Checkpoint(entry.id(), 40_000L, true, 1L, pinned));
            return null;
        }).join();
        finish(controller.control(player, group, MusicPlaybackController.Action.RESUME));
        var gone = new MusicMedia.ReadException(MusicFailure.Code.VERSION_GONE);
        for (int i = 0; i < boxes.size(); i++)
            completion.ended(boxes.get(i).getLocation(), members.get(i).id(), track("queued"), gone);
        var expected = controller.snapshot(group);
        assertEquals(pinned, expected.mediaVersion());
        assertEquals(40_000L, expected.positionMillis());
        assertTrue(controller.needsRestart(group));
        assertEquals(MusicProblem.Code.VERSION_GONE,
                assertThrows(MusicProblem.class, () -> controller.retryOutputs(player, group)).code());
        verify(backend, times(2)).playProgram(any(), any(), any(), any(), any());

        finish(controller.restartCurrent(player, expected));
        assertEquals(entry, controller.program(group).current());
        assertFalse(store.snapshot().checkpoints().containsKey(group));
        var playback = org.mockito.ArgumentCaptor.forClass(JukeboxPlaybackService.ProgramPlayback.class);
        verify(backend, times(4)).playProgram(any(), any(), any(), playback.capture(), any());
        assertNull(playback.getValue().mediaVersion());
        assertEquals(0L, playback.getValue().recoveryPosition());
        assertFalse(controller.needsRestart(group));
        assertNotEquals(expected.generation(), controller.snapshot(group).generation());
    }

    private void loseOutput(int member, OutputLoss loss) {
        var box = boxes.get(member);
        playing.remove(box.getBlock());
        controller.outputInvalidated(box.getLocation(), members.get(member).id(), loss);
    }
    private MusicTrack track(String id) {
        return MusicTestTracks.managed(id, new TrackDetails(id,null,null, null));
    }
    private void finish(CompletableFuture<?> result) throws Exception {
        while (!result.isDone()) runMain();
        result.join();
    }
    private void runMain() throws Exception {
        var work = mainJobs.poll(5,TimeUnit.SECONDS);
        assertNotNull(work,"A music store completion must return to the main thread");
        work.run();
    }
}

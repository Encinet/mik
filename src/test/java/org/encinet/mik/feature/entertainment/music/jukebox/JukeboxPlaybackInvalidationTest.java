package org.encinet.mik.feature.entertainment.music.jukebox;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Jukebox;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.encinet.mik.feature.entertainment.music.MusicTestTracks;
import org.encinet.mik.feature.entertainment.music.catalog.MusicTrack;
import org.encinet.mik.feature.entertainment.music.catalog.TrackDetails;
import org.encinet.mik.feature.entertainment.music.device.JukeboxExperienceMode;
import org.encinet.mik.feature.entertainment.music.device.JukeboxIdentity;
import org.encinet.mik.feature.entertainment.music.device.JukeboxSettingsStore;
import org.encinet.mik.feature.entertainment.music.device.JukeboxSoundSettings;
import org.encinet.mik.feature.entertainment.music.disc.MusicDiscFactory;
import org.encinet.mik.feature.entertainment.music.disc.MusicDiscKeys;
import org.encinet.mik.feature.entertainment.music.disc.MusicDiscResolver;
import org.encinet.mik.feature.entertainment.music.gateway.MusicMedia;
import org.encinet.mik.feature.entertainment.music.gateway.MusicRequestLimiter;
import org.encinet.mik.feature.entertainment.music.lyrics.LyricDisplayService;
import org.encinet.mik.protocol.music.MusicMediaDescriptor;
import org.encinet.mik.protocol.music.MusicRepresentation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.MockedStatic;
import su.plo.voice.api.server.PlasmoVoiceServer;

class JukeboxPlaybackInvalidationTest {
    private record Output(PlaybackCallbacks callbacks, PlaybackSession session, MusicMedia.MediaLease initialLease) {}
    private record Loss(Location location, UUID device, JukeboxPlaybackService.OutputLoss reason) {}
    private enum Check { AUDIENCE_REFRESH, BACKEND_CHECK, CHUNK_UNLOAD, QUEUED_COMPLETION }

    private final World world = mock(World.class);
    private final JukeboxSettingsStore settings = mock(JukeboxSettingsStore.class);
    private final MusicDiscResolver discs = mock(MusicDiscResolver.class);
    private final MusicTrack track = MusicTestTracks.managed("fill", new TrackDetails("Fill", null, null, null));
    private final JukeboxPlaybackService.ProgramPlayback program = new JukeboxPlaybackService.ProgramPlayback();
    private final MusicMedia media = mock(MusicMedia.class);
    private final Map<Location, Output> outputs = new HashMap<>();
    private final ArrayDeque<Runnable> main = new ArrayDeque<>();
    private final List<Loss> losses = new ArrayList<>();
    private final JukeboxPlaybackService.CompletionListener completion = mock(JukeboxPlaybackService.CompletionListener.class);
    private MockedStatic<Bukkit> bukkit;
    private JukeboxPlaybackService playback;

    @BeforeEach void startService() {
        bukkit = mockStatic(Bukkit.class);
        var plugin = mock(JavaPlugin.class);
        var scheduler = mock(BukkitScheduler.class);
        bukkit.when(Bukkit::isPrimaryThread).thenReturn(true);
        bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
        when(scheduler.runTask(eq(plugin), any(Runnable.class))).thenAnswer(call -> {
            main.add(call.getArgument(1));
            return null;
        });
        when(world.getUID()).thenReturn(UUID.randomUUID());
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
        when(settings.read(any())).thenReturn(JukeboxSoundSettings.defaults());
        when(settings.readExperienceMode(any())).thenReturn(JukeboxExperienceMode.MUSIC);

        var lease = mock(MusicMedia.MediaLease.class);
        when(lease.descriptor()).thenReturn(MusicMediaDescriptor.newBuilder()
                .setRepresentation(MusicRepresentation.ENCODED_AUDIO).setRepresentationVersion(1).build());
        doReturn(CompletableFuture.completedFuture(lease)).when(media).open(any(), any());
        try (var audio = mockConstruction(AudioPlaybackEngine.class)) {
            playback = new JukeboxPlaybackService(plugin, mock(PlasmoVoiceServer.class), discs, mock(MusicDiscFactory.class),
                    media, mock(JukeboxPlaybackNotifier.class), mock(VanillaRecordSilencer.class),
                    settings, mock(LyricDisplayService.class), mock(MusicRequestLimiter.class));
            when(audio.constructed().getFirst().create(any(), any(), any(), any(), any(), any(), any(), any()))
                    .thenAnswer(call -> {
                        var session = mock(PlaybackSession.class);
                        outputs.put(call.getArgument(0), new Output(call.getArgument(3), session, call.getArgument(7)));
                        return session;
                    });
        }
        playback.setOutputInvalidated((location, id, reason) -> losses.add(new Loss(location, id, reason)));
        playback.setCompletionListener(completion);
        playback.enable();
    }

    @AfterEach void stopService() {
        try {
            if (playback != null) playback.close();
        } finally {
            bukkit.close();
        }
    }

    @Test void replacingAnEmptyFollowerStopsItsAudioEvenWhenAnotherJukeboxOccupiesTheSameBlock() {
        var block = block(4);
        var other = block(8);
        var original = place(block);
        start(original);
        start(place(other));
        tick();
        var device = JukeboxIdentity.read(original);
        assertNotNull(device);
        var old = outputs.get(block.getLocation());
        var healthy = outputs.get(other.getLocation());
        verify(old.session()).start();
        verify(healthy.session()).start();

        var replacement = place(block);
        playback.refreshOutputAudience();
        assertFalse(playback.isPlaying(block));
        assertTrue(playback.isPlaying(other));
        verify(old.session()).stop();
        verify(healthy.session(), never()).stop();
        assertEquals(List.of(new Loss(block.getLocation(), device, JukeboxPlaybackService.OutputLoss.REPLACED)), losses);

        start(replacement);
        tick();
        old.callbacks().cancelled();
        old.callbacks().finished();
        tick();
        assertNotEquals(device, JukeboxIdentity.read(replacement));
        assertTrue(playback.isPlaying(block));
        verify(outputs.get(block.getLocation()).session(), never()).stop();
        verifyNoInteractions(completion);

        outputs.get(block.getLocation()).callbacks().finished();
        tick();
        assertFalse(playback.isPlaying(block));
        assertTrue(playback.isPlaying(other));
        verify(completion).ended(block.getLocation(), JukeboxIdentity.read(replacement), track, null);
        verifyNoMoreInteractions(completion);
    }

    @ParameterizedTest
    @EnumSource(Check.class)
    void removingAnUnregisteredJukeboxWithAnInsertedDiscStopsItsAudioWithoutCompletingTheTrack(Check check) {
        var block = block(4);
        var box = place(block);
        var disc = mock(ItemStack.class);
        var material = mock(Material.class);
        var meta = mock(ItemMeta.class);
        var data = mock(PersistentDataContainer.class);
        when(disc.getType()).thenReturn(material);
        when(disc.getItemMeta()).thenReturn(meta);
        when(meta.getPersistentDataContainer()).thenReturn(data);
        when(data.get(MusicDiscKeys.TRACK, PersistentDataType.STRING)).thenReturn(track.id());
        when(box.getRecord()).thenReturn(disc);
        when(box.hasRecord()).thenReturn(true);
        when(discs.resolve(disc)).thenReturn(track);
        assertTrue(playback.playInsertedDisc(null, box));
        tick();
        var output = outputs.get(block.getLocation());
        verify(output.session()).start();
        assertNotNull(output.initialLease());
        doAnswer(_ -> { output.initialLease().close(); return null; }).when(output.session()).stop();
        if (check == Check.QUEUED_COMPLETION) output.callbacks().finished();
        var air = mock(BlockState.class);
        when(block.getType()).thenReturn(Material.AIR);
        when(block.getState(false)).thenReturn(air);
        switch (check) {
            case AUDIENCE_REFRESH -> playback.refreshOutputAudience();
            case BACKEND_CHECK -> {
                assertFalse(output.callbacks().isValid());
                output.callbacks().cancelled();
            }
            case CHUNK_UNLOAD -> {
                var chunk = mock(Chunk.class);
                when(chunk.getWorld()).thenReturn(world);
                playback.validateOutputs(chunk);
            }
            case QUEUED_COMPLETION -> tick();
        }
        assertFalse(playback.isPlaying(block));
        verify(output.session()).stop();
        verify(output.initialLease()).close();
        assertEquals(List.of(new Loss(block.getLocation(), JukeboxIdentity.read(box),
                JukeboxPlaybackService.OutputLoss.REPLACED)), losses);
        verifyNoInteractions(completion);
    }

    @Test void unloadedWaitingRhythmOutputIsRetiredWithoutLookingUpItsBlockOrStartingMedia() {
        var block = block(4);
        var box = place(block);
        when(settings.readExperienceMode(box)).thenReturn(JukeboxExperienceMode.RHYTHM);
        start(box);
        assertEquals(JukeboxRhythmReadiness.WAITING_FOR_PLAYER, playback.rhythmReadiness(block));
        when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(false);
        clearInvocations(world);
        playback.refreshOutputAudience();
        assertFalse(playback.isPlaying(block));
        assertEquals(List.of(new Loss(block.getLocation(), JukeboxIdentity.read(box),
                JukeboxPlaybackService.OutputLoss.UNLOADED)), losses);
        verify(world, never()).getBlockAt(any(Location.class));
        verifyNoInteractions(media);
    }

    private Block block(int x) {
        var location = new Location(world, x, 64, 0);
        var block = mock(Block.class);
        when(world.getBlockAt(location)).thenReturn(block);
        when(block.getLocation()).thenReturn(location);
        return block;
    }

    private Jukebox place(Block block) {
        var box = mock(Jukebox.class);
        var identity = new AtomicReference<String>();
        var data = mock(PersistentDataContainer.class);
        when(data.get(any(), eq(PersistentDataType.STRING))).thenAnswer(_ -> identity.get());
        doAnswer(call -> { identity.set(call.getArgument(2)); return null; })
                .when(data).set(any(), eq(PersistentDataType.STRING), anyString());
        when(box.getPersistentDataContainer()).thenReturn(data);
        Location location = block.getLocation();
        when(box.getLocation()).thenReturn(location);
        when(box.getBlock()).thenReturn(block);
        when(box.update(anyBoolean(), anyBoolean())).thenReturn(true);
        when(block.getState(false)).thenReturn(box);
        when(block.getType()).thenReturn(Material.JUKEBOX);
        return box;
    }

    private void start(Jukebox box) {
        assertTrue(playback.playRecordOutput(null, box, track, program, false, PlaybackOrigin.AUTOMATIC));
    }

    private void tick() {
        while (!main.isEmpty()) main.remove().run();
    }
}

package org.encinet.mik.feature.entertainment.music.device;

import java.util.UUID;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Jukebox;
import org.bukkit.persistence.PersistentDataType;

/** The identity stored on the block entity. Callers commit changes with the jukebox snapshot. */
public final class JukeboxIdentity {
    private static final NamespacedKey KEY = new NamespacedKey("mik", "music_device_id");

    private JukeboxIdentity() {}

    public static UUID read(Jukebox jukebox) {
        String value = jukebox.getPersistentDataContainer().get(KEY, PersistentDataType.STRING);
        if (value == null) return null;
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    public static UUID ensure(Jukebox jukebox) {
        UUID id = read(jukebox);
        return id == null ? assignNew(jukebox) : id;
    }

    public static UUID assignNew(Jukebox jukebox) {
        UUID id = UUID.randomUUID();
        jukebox.getPersistentDataContainer().set(KEY, PersistentDataType.STRING, id.toString());
        return id;
    }
}

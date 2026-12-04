package org.encinet.mik.feature.community.chat.bridge;

import com.google.protobuf.ByteString;
import org.encinet.mik.feature.community.chat.game.GamePrivateKeys.Scope;
import org.encinet.mik.protocol.GamePrivateQuery;
import org.encinet.mik.protocol.GamePrivateResult;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.UUID;

public final class GamePrivateExchange {
    private GamePrivateExchange() { }

    public static Scope scope(GamePrivateQuery query) {
        var bound = query.getScope();
        var sessions = bound.getSessions();
        return new Scope(bound.getConnectionId(), bound.getRequestId(), UUID.fromString(bound.getSenderUuid()),
                UUID.fromString(bound.getTargetUuid()), sessions.getSender(), sessions.getTarget());
    }

    /** The caller transfers a key authorized for this exact query by the game thread. */
    public static GamePrivateResult finish(GamePrivateQuery query, byte[] key) {
        if (key == null) return GamePrivateResult.getDefaultInstance();
        try {
            var sealed = query.getSealed();
            if (sealed.isEmpty()) return GamePrivateResult.newBuilder().setKey(ByteString.copyFrom(key)).build();
            if (sealed.size() < 29 || sealed.size() > 1052) return GamePrivateResult.getDefaultInstance();
            byte[] frame = sealed.toByteArray();
            var cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, frame, 0, 12));
            byte[] clear = cipher.doFinal(frame, 12, frame.length - 12);
            try {
                String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(clear)).toString();
                return GamePrivateResult.newBuilder().setText(text).build();
            } finally { Arrays.fill(clear, (byte) 0); }
        } catch (GeneralSecurityException | CharacterCodingException invalid) {
            return GamePrivateResult.getDefaultInstance();
        } finally { Arrays.fill(key, (byte) 0); }
    }
}

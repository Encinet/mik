package org.encinet.mik.feature.community.chat.game;

import org.encinet.mik.feature.community.chat.model.ChatChannel;

import java.util.UUID;

record ChatChannelState(ChatChannel channel, UUID targetId) {

    static ChatChannelState publicChannel() {
        return new ChatChannelState(ChatChannel.PUBLIC, null);
    }

    static ChatChannelState staff() {
        return new ChatChannelState(ChatChannel.STAFF, null);
    }

    static ChatChannelState privateChannel(UUID targetId) {
        return new ChatChannelState(ChatChannel.PRIVATE, targetId);
    }
}

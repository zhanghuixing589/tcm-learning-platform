package cn.tcm.platform.messaging.application;

import java.util.List;

public final class DirectMessageTypes {
    private DirectMessageTypes() {}

    public enum Scope { EVERYONE, FOLLOWING, MUTUAL, NOBODY }
    public record Settings(Scope dmScope, long lockVersion) {}
    public record Peer(String id, String nickname, String avatarUrl) {}
    public record Conversation(String id, Peer peer, String action, String lastMessageAt, String preview) {}
    public record Message(String id, String conversationId, String seqNo, String senderId,
                          String messageType, String status, String contentText, String createdAt) {}
    public record History(Conversation conversation, List<Message> items, String nextBeforeSeq, boolean hasMore) {}
    public record Incoming(String id, String conversationId, Peer peer, String contentText,
                           String createdAt, String status, long lockVersion) {}
    public record Send(String clientMessageId, String messageType, String contentText) {}
    public record Decision(Long lockVersion, Send reply) {}
}

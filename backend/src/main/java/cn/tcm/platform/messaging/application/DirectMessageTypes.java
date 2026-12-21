package cn.tcm.platform.messaging.application;

import java.util.List;

public final class DirectMessageTypes {
    private DirectMessageTypes() {}

    public enum Scope { EVERYONE, FOLLOWING, MUTUAL, NOBODY }
    public record Settings(Scope dmScope, long lockVersion) {}
    public record Peer(String id, String nickname, String avatarUrl) {}
    public record Conversation(String id, Peer peer, String action, String lastMessageAt, String preview, boolean pinned, boolean active) {}
    public record Message(String id, String conversationId, String seqNo, String senderId,
                          String messageType, String status, String contentText, String createdAt,
                          String attachmentId, Quote quote, long lockVersion, String reeditUntil) {}
    public record Quote(String id, String status, String text) {}
    public record Forward(List<String> messageIds,List<String> conversationIds,String note) {}
    public record Outcome(String conversationId, String sourceId, boolean success, String error) {}
    public record History(Conversation conversation, List<Message> items, String nextBeforeSeq, boolean hasMore) {}
    public record Incoming(String id, String conversationId, Peer peer, String contentText,
                           String createdAt, String status, long lockVersion) {}
    public record Send(String clientMessageId, String messageType, String contentText, String attachmentId, String replyToMessageId) {
        public Send(String key,String type,String text) { this(key,type,text,null,null); }
    }
    public record Decision(Long lockVersion, Send reply) {}
}

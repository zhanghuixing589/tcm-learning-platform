package cn.tcm.platform.messaging.domain;

/** Canonical database key for one private conversation. No contact permission is implied. */
public record ConversationPair(long lowId, long highId) {
    public ConversationPair {
        if (lowId <= 0 || highId <= lowId) {
            throw new IllegalArgumentException("Expected two distinct, ordered user IDs");
        }
    }

    public static ConversationPair of(long first, long second) {
        return new ConversationPair(Math.min(first, second), Math.max(first, second));
    }
}

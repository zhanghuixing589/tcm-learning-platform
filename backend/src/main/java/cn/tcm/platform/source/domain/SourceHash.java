package cn.tcm.platform.source.domain;

import java.security.MessageDigest;
import java.util.HexFormat;

public final class SourceHash {
    private SourceHash() {}
    public static String hash(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}

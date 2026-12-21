package cn.tcm.platform.messaging.domain;

import cn.tcm.platform.common.ApiException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

public final class DirectText {
    private DirectText() {}

    private static final Pattern CONTACT = Pattern.compile(
            "https?[:/]|www\\.|://|@|(?:[\\p{L}\\d-]+\\.)+[a-z]{2,}|\\.中国|\\d{5,}|"
            + "微信|加微|微[信芯]|薇信|电话|手机号码?|联系方式|邮箱|扣扣|企鹅号|qq|wechat|weixin|vx|v信|加v|telegram|whatsapp");
    private static final Pattern SEPARATORS = Pattern.compile("[\\s\\p{Z}\\p{Cf}_()\\-]+");
    private static final Pattern ID = Pattern.compile("[a-zA-Z0-9_.:-]{8,64}");
    private static final Pattern COMMAND_KEY = Pattern.compile("[!-~]{8,128}");

    public static void checkKey(String key) {
        if (key == null || !COMMAND_KEY.matcher(key).matches()) throw ApiException.invalid("操作标识须为8～128位可见 ASCII 字符");
    }

    public static String clientId(String value) {
        if (value == null || !ID.matcher(value).matches()) throw ApiException.invalid("消息标识无效");
        return value;
    }

    public static String normalize(String raw) {
        if (raw == null || raw.length() > 8000) throw ApiException.invalid("请输入有效的文字消息");
        String text = raw.replace("\r\n", "\n").replace('\r', '\n').strip();
        if (text.codePointCount(0, text.length()) > 2000 || SEPARATORS.matcher(text).replaceAll("").isEmpty()
                || text.codePoints().anyMatch(c -> (Character.isISOControl(c) && c != '\n' && c != '\t')
                || Character.getType(c) == Character.SURROGATE)) {
            throw ApiException.invalid("请输入 1～2000 字的文字消息");
        }
        return text;
    }

    public static void validateRequest(String text) {
        String value = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        value = SEPARATORS.matcher(value).replaceAll("").replace('。', '.');
        if (text.codePointCount(0, text.length()) > 200 || CONTACT.matcher(value).find()) {
            throw ApiException.invalid("消息请求限 200 字纯文字，请勿包含链接或联系方式");
        }
    }

    public static byte[] hash(String text) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}

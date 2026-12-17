package com.example.excelexport.infrastructure.security;

import com.example.excelexport.domain.auth.AuthenticatedUser;
import com.example.excelexport.domain.auth.TokenIssuer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 手写的 HS256 JWT 签发与校验，不引入 JWT 库。
 *
 * 取舍：本服务只需要固定的 HS256 对称签名和四个固定 claim，手写可以少一个依赖，
 * 但必须自己守住几条线——
 * 1. 算法固定：verify 强制 header 中 alg 必须为 HS256，绝不按 token 自报的 alg
 *    选择校验方式，防止 alg=none / 算法混淆攻击；
 * 2. 签名比较用 MessageDigest.isEqual 做常量时间比较，防时序攻击；
 * 3. JSON 拼装时对 username 做完整转义，解析时正确还原转义，避免注入/截断。
 * 若以后需要 RS256、JWK 轮换或多 issuer，应换成成熟的 JWT 库，不要继续手写扩展。
 */
@Component
public class JwtTokenService implements TokenIssuer {

    private static final String HEADER_JSON = "{\"alg\":\"HS256\",\"typ\":\"JWT\"}";
    private static final Pattern ALG_PATTERN =
            Pattern.compile("\"alg\"\\s*:\\s*\"([^\"]*)\"");
    private static final Pattern TYP_PATTERN =
            Pattern.compile("\"typ\"\\s*:\\s*\"([^\"]*)\"");
    private static final Pattern EXP_PATTERN =
            Pattern.compile("\"exp\"\\s*:\\s*(-?\\d+)");
    private static final int MIN_SECRET_BYTES = 32;

    private final byte[] secretBytes;
    private final long expirationSeconds;

    public JwtTokenService(@Value("${auth.jwt.secret}") String secret,
                           @Value("${auth.jwt.expiration-seconds:86400}") long expirationSeconds) {
        byte[] bytes = secret == null ? new byte[0] : secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "JWT 签名密钥未配置或太短：请设置环境变量 JWT_SECRET（auth.jwt.secret），"
                            + "且 UTF-8 字节长度至少为 32 字节");
        }
        if (expirationSeconds > 7L * 24L * 3600L) {
            throw new IllegalStateException("JWT 有效期不能超过 7 天，当前配置秒数: " + expirationSeconds);
        }
        this.secretBytes = bytes;
        this.expirationSeconds = expirationSeconds;
    }

    @Override
    public String issue(AuthenticatedUser user) {
        long issuedAt = System.currentTimeMillis() / 1000L;
        long expiresAt = issuedAt + expirationSeconds;
        String payloadJson = "{\"sub\":\"" + user.getId()
                + "\",\"username\":\"" + escapeJson(user.getUsername())
                + "\",\"iat\":" + issuedAt
                + ",\"exp\":" + expiresAt + "}";
        String signingInput = base64UrlEncode(HEADER_JSON.getBytes(StandardCharsets.UTF_8))
                + "." + base64UrlEncode(payloadJson.getBytes(StandardCharsets.UTF_8));
        return signingInput + "." + base64UrlEncode(sign(signingInput));
    }

    @Override
    public long expirationSeconds() {
        return expirationSeconds;
    }

    /**
     * 校验 token 并还原用户身份；任何一步不通过都返回 empty，不抛异常、不泄露原因。
     */
    public Optional<AuthenticatedUser> verify(String token) {
        try {
            if (token == null) {
                return Optional.empty();
            }
            String[] parts = token.split("\\.", -1);
            if (parts.length != 3) {
                return Optional.empty();
            }
            String headerJson = new String(base64UrlDecode(parts[0]), StandardCharsets.UTF_8);
            Matcher algMatcher = ALG_PATTERN.matcher(headerJson);
            if (!algMatcher.find() || !"HS256".equals(algMatcher.group(1))) {
                return Optional.empty();
            }
            Matcher typMatcher = TYP_PATTERN.matcher(headerJson);
            if (!typMatcher.find() || !"JWT".equals(typMatcher.group(1))) {
                return Optional.empty();
            }
            byte[] expectedSignature = sign(parts[0] + "." + parts[1]);
            byte[] actualSignature = base64UrlDecode(parts[2]);
            if (!MessageDigest.isEqual(expectedSignature, actualSignature)) {
                return Optional.empty();
            }
            String payloadJson = new String(base64UrlDecode(parts[1]), StandardCharsets.UTF_8);
            Matcher expMatcher = EXP_PATTERN.matcher(payloadJson);
            if (!expMatcher.find()) {
                return Optional.empty();
            }
            long expiresAt = Long.parseLong(expMatcher.group(1));
            if (expiresAt <= System.currentTimeMillis() / 1000L) {
                return Optional.empty();
            }
            String subject = readJsonString(payloadJson, "sub");
            String username = readJsonString(payloadJson, "username");
            if (subject == null || username == null || username.isEmpty()) {
                return Optional.empty();
            }
            Long userId = Long.valueOf(subject);
            if (userId <= 0) {
                return Optional.empty();
            }
            return Optional.of(new AuthenticatedUser(userId, username));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private byte[] sign(String signingInput) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secretBytes, "HmacSHA256"));
            return mac.doFinal(signingInput.getBytes(StandardCharsets.US_ASCII));
        } catch (Exception e) {
            throw new IllegalStateException("JWT 签名失败", e);
        }
    }

    private static String base64UrlEncode(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static byte[] base64UrlDecode(String value) {
        return Base64.getUrlDecoder().decode(value);
    }

    private static String escapeJson(String value) {
        StringBuilder builder = new StringBuilder(value.length() + 8);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"':
                    builder.append("\\\"");
                    break;
                case '\\':
                    builder.append("\\\\");
                    break;
                case '\b':
                    builder.append("\\b");
                    break;
                case '\f':
                    builder.append("\\f");
                    break;
                case '\n':
                    builder.append("\\n");
                    break;
                case '\r':
                    builder.append("\\r");
                    break;
                case '\t':
                    builder.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        builder.append(String.format("\\u%04x", (int) c));
                    } else {
                        builder.append(c);
                    }
                    break;
            }
        }
        return builder.toString();
    }

    /**
     * 从扁平 JSON 对象中读取指定字符串字段并还原转义；字段不存在或格式非法时返回 null。
     * 只服务于本类自己签发的 payload 结构，不是通用 JSON 解析器。
     */
    private static String readJsonString(String json, String field) {
        String key = "\"" + field + "\"";
        int keyIndex = json.indexOf(key);
        if (keyIndex < 0) {
            return null;
        }
        int i = keyIndex + key.length();
        i = skipWhitespace(json, i);
        if (i >= json.length() || json.charAt(i) != ':') {
            return null;
        }
        i = skipWhitespace(json, i + 1);
        if (i >= json.length() || json.charAt(i) != '"') {
            return null;
        }
        i++;
        StringBuilder builder = new StringBuilder();
        while (i < json.length()) {
            char c = json.charAt(i);
            if (c == '"') {
                return builder.toString();
            }
            if (c == '\\') {
                if (i + 1 >= json.length()) {
                    return null;
                }
                char escaped = json.charAt(i + 1);
                switch (escaped) {
                    case '"':
                        builder.append('"');
                        i += 2;
                        break;
                    case '\\':
                        builder.append('\\');
                        i += 2;
                        break;
                    case '/':
                        builder.append('/');
                        i += 2;
                        break;
                    case 'b':
                        builder.append('\b');
                        i += 2;
                        break;
                    case 'f':
                        builder.append('\f');
                        i += 2;
                        break;
                    case 'n':
                        builder.append('\n');
                        i += 2;
                        break;
                    case 'r':
                        builder.append('\r');
                        i += 2;
                        break;
                    case 't':
                        builder.append('\t');
                        i += 2;
                        break;
                    case 'u':
                        if (i + 5 >= json.length()) {
                            return null;
                        }
                        builder.append((char) Integer.parseInt(json.substring(i + 2, i + 6), 16));
                        i += 6;
                        break;
                    default:
                        return null;
                }
            } else {
                builder.append(c);
                i++;
            }
        }
        return null;
    }

    private static int skipWhitespace(String json, int from) {
        int i = from;
        while (i < json.length() && Character.isWhitespace(json.charAt(i))) {
            i++;
        }
        return i;
    }
}

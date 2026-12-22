package io.throughline.observability;

import java.util.regex.Pattern;

/**
 * 敏感信息脱敏（技术方案 §15）：日志与错误摘要中禁止出现密码、令牌、密钥与个人联系方式。
 *
 * <p>仅用于日志/错误文本；正式产物与审计日志本身不保存完整敏感正文。
 */
public final class SensitiveDataMasker {

    private static final String MASK = "***";

    private static final Pattern SECRET_ASSIGNMENT = Pattern.compile(
            "(?i)\\b(password|passwd|pwd|secret|token|api[-_]?key|credential)\\b"
                    + "(\\s*[:=]\\s*)(\"[^\"]*\"|'[^']*'|[^\\s,;]+)");
    private static final Pattern BEARER = Pattern.compile("(?i)\\bBearer\\s+[A-Za-z0-9._~+/-]+=*");
    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");
    private static final Pattern ID_CARD = Pattern.compile("(?<![0-9A-Za-z])\\d{17}[0-9Xx](?![0-9A-Za-z])");

    private SensitiveDataMasker() {
    }

    /** 对文本做脱敏；null 或空白原样返回。幂等：重复处理不会继续改变已脱敏内容。 */
    public static String mask(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String masked = BEARER.matcher(text).replaceAll("Bearer " + MASK);
        masked = SECRET_ASSIGNMENT.matcher(masked).replaceAll("$1$2" + MASK);
        masked = EMAIL.matcher(masked).replaceAll("***@***");
        masked = PHONE.matcher(masked).replaceAll(MASK);
        masked = ID_CARD.matcher(masked).replaceAll(MASK);
        return masked;
    }
}

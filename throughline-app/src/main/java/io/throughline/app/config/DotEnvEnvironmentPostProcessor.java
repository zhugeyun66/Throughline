package io.throughline.app.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * 以 UTF-8 读取仓库根目录的 {@code .env} 并加入 Spring Environment。
 *
 * <p>直接使用 {@code spring.config.import=optional:file:./.env[.properties]} 时，Spring 的
 * {@code .properties} 解析器按 ISO-8859-1 解码中文，导致中文项目标识/操作人变成乱码；
 * 且在 properties 文件中写成大写环境变量风格的键不能按松散绑定映射到
 * {@code throughline.security.members[i]}。这里按 UTF-8 解析并加入属性源，优先级为：
 * 命令行参数 / 系统属性 / 进程环境变量 &gt; {@code .env} &gt; {@code application.yml}。
 */
public class DotEnvEnvironmentPostProcessor implements EnvironmentPostProcessor {

    private static final String PROPERTY_SOURCE_NAME = "throughlineDotEnv";
    private static final Pattern UNICODE_ESCAPE = Pattern.compile("\\\\u([0-9a-fA-F]{4})");
    private static final Pattern KEY_PATTERN = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (environment.getPropertySources().contains(PROPERTY_SOURCE_NAME)) {
            return;
        }
        // 测试环境禁用本地 .env（避免开发机上的 DEMO/连接器开关污染集成测试）；系统属性优先。
        if ("false".equalsIgnoreCase(System.getProperty("throughline.dotenv.enabled", "true"))) {
            return;
        }
        Path file = locate();
        if (file == null) {
            return;
        }
        Map<String, String> values = parseFile(file);
        if (values.isEmpty()) {
            return;
        }
        MapPropertySource source = new MapPropertySource(PROPERTY_SOURCE_NAME, new LinkedHashMap<>(values));
        if (environment.getPropertySources().contains("systemEnvironment")) {
            environment.getPropertySources().addAfter("systemEnvironment", source);
        } else if (environment.getPropertySources().contains("systemProperties")) {
            environment.getPropertySources().addAfter("systemProperties", source);
        } else {
            environment.getPropertySources().addLast(source);
        }
    }

    /** 定位 .env：优先系统属性 throughline.dotenv.file，其次当前工作目录与上级目录。 */
    static Path locate() {
        String configured = System.getProperty("throughline.dotenv.file");
        if (configured != null && !configured.isBlank()) {
            Path path = Paths.get(configured);
            return Files.isRegularFile(path) ? path.toAbsolutePath() : null;
        }
        Path current = Paths.get("").toAbsolutePath();
        List<Path> candidates = new ArrayList<>();
        candidates.add(current.resolve(".env"));
        if (current.getParent() != null) {
            candidates.add(current.getParent().resolve(".env"));
        }
        for (Path candidate : candidates) {
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    static Map<String, String> parseFile(Path file) {
        try {
            return parse(Files.readAllLines(file, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("读取 .env 失败：" + file, e);
        }
    }

    static Map<String, String> parse(List<String> lines) {
        Map<String, String> values = new LinkedHashMap<>();
        for (String rawLine : lines) {
            String line = rawLine.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (line.startsWith("export ")) {
                line = line.substring(7).strip();
            }
            int separator = line.indexOf('=');
            if (separator < 1) {
                continue;
            }
            String key = line.substring(0, separator).trim();
            if (!KEY_PATTERN.matcher(key).matches()) {
                continue;
            }
            String value = line.substring(separator + 1).trim();
            if (value.length() >= 2
                    && ((value.startsWith("\"") && value.endsWith("\""))
                            || (value.startsWith("'") && value.endsWith("'")))) {
                value = value.substring(1, value.length() - 1);
            }
            values.put(key, decodeUnicodeEscapes(value));
        }
        return values;
    }

    private static String decodeUnicodeEscapes(String value) {
        if (value.indexOf("\\u") < 0) {
            return value;
        }
        Matcher matcher = UNICODE_ESCAPE.matcher(value);
        StringBuilder decoded = new StringBuilder();
        int last = 0;
        while (matcher.find()) {
            decoded.append(value, last, matcher.start());
            decoded.append((char) Integer.parseInt(matcher.group(1), 16));
            last = matcher.end();
        }
        decoded.append(value, last, value.length());
        return decoded.toString();
    }
}

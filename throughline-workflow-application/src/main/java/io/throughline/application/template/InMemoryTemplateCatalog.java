package io.throughline.application.template;

import io.throughline.application.port.TemplateCatalog;
import io.throughline.artifact.TemplateVersion;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 内存模板目录：按版本提供模板包。
 *
 * <p>模板包的持久化与模板管理权限在后续里程碑落地；这里用于闭环测试与本地装配。
 */
public final class InMemoryTemplateCatalog implements TemplateCatalog {

    private final Map<String, TemplateVersion> templates = new LinkedHashMap<>();

    public InMemoryTemplateCatalog(Collection<TemplateVersion> versions) {
        for (TemplateVersion version : versions) {
            templates.put(version.version(), version);
        }
    }

    public InMemoryTemplateCatalog(TemplateVersion... versions) {
        this(java.util.List.of(versions));
    }

    @Override
    public Optional<TemplateVersion> find(String version) {
        return Optional.ofNullable(templates.get(version));
    }
}

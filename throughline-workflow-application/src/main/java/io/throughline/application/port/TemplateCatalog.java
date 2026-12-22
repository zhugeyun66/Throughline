package io.throughline.application.port;

import io.throughline.artifact.TemplateVersion;
import java.util.Optional;

/**
 * 模板目录端口：按版本读取模板包。
 *
 * <p>校验与编写必须按工作流快照的模板版本取模板，不能按项目当前版本，
 * 否则模板升级会悄悄改变在途流程的校验标准（技术方案 §8.1）。
 */
public interface TemplateCatalog {

    /** 按版本读取模板包；版本不存在时返回空。 */
    Optional<TemplateVersion> find(String version);
}

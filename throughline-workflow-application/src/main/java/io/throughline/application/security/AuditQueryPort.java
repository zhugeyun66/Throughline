package io.throughline.application.security;

import java.util.List;

/**
 * 审计查询端口：合规审计按项目读取高权限动作记录（技术方案 §15）。
 */
public interface AuditQueryPort {

    /** 按发生时间升序返回项目的全部审计记录（不包含完整业务正文）。 */
    List<AuditEntry> findByProject(String projectId);
}

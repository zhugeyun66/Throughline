package io.throughline.springai.support;

import io.throughline.springai.tools.ToolCallAudit;
import io.throughline.springai.tools.ToolCallAuditRepository;
import java.util.ArrayList;
import java.util.List;

/** 内存工具审计仓库。 */
public final class InMemoryToolAuditRepository implements ToolCallAuditRepository {

    private final List<ToolCallAudit> audits = new ArrayList<>();

    @Override
    public void record(ToolCallAudit audit) {
        audits.add(audit);
    }

    public List<ToolCallAudit> audits() {
        return List.copyOf(audits);
    }

    public ToolCallAudit last() {
        return audits.get(audits.size() - 1);
    }
}

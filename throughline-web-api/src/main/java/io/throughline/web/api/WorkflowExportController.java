package io.throughline.web.api;

import io.throughline.web.api.query.ExportDocumentService;
import io.throughline.web.api.query.ExportDocumentService.Document;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 导出文件下载（技术方案 §7.8）：干净的 PRD Markdown 与评审摘要分别导出。
 *
 * <p>只有已确认导出的工作流可以下载；未导出时返回 409 {@code PRECONDITION_FAILED}。
 */
@RestController
@RequestMapping("/api/workflows/{workflowId}/export")
public class WorkflowExportController {

    private static final MediaType TEXT_MARKDOWN = new MediaType("text", "markdown", StandardCharsets.UTF_8);

    private final ExportDocumentService exports;

    public WorkflowExportController(ExportDocumentService exports) {
        this.exports = exports;
    }

    /** 下载干净的 PRD Markdown（含需求版本、模板版本、PRD 版本、导出时间与内容哈希）。 */
    @GetMapping("/prd")
    public ResponseEntity<String> prd(@PathVariable UUID workflowId) {
        return download(exports.prd(workflowId));
    }

    /** 下载单独的评审摘要（评审问题与用户决策），不影响 PRD 导出文件。 */
    @GetMapping("/review-summary")
    public ResponseEntity<String> reviewSummary(@PathVariable UUID workflowId) {
        return download(exports.reviewSummary(workflowId));
    }

    private static ResponseEntity<String> download(Document document) {
        return ResponseEntity.ok()
                .contentType(TEXT_MARKDOWN)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + document.fileName() + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .body(document.markdown());
    }
}

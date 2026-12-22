package io.throughline.external;

import com.fasterxml.jackson.databind.JsonNode;
import io.throughline.application.agent.AgentInvocationException;
import java.util.List;

/**
 * 评审隔离守卫：评审请求不得携带作者私有上下文、澄清问答或未经批准的专家意见
 * （技术方案 §2.6、§11.2）。
 *
 * <p>上下文组装器已经保证隔离；这里在真正出域之前再核对一次，防止后续改动破坏隔离。
 */
public final class ReviewIsolationGuard {

    /** 评审输入包中禁止出现的字段。 */
    public static final List<String> FORBIDDEN_FIELDS =
            List.of("authorPrivateNotes", "clarificationHistory", "expertAdvice");

    private ReviewIsolationGuard() {
    }

    /** 校验输入包；发现禁止字段时抛出不可恢复异常。 */
    public static void verify(String inputPackageJson) {
        JsonNode root = ExternalAgentJson.readTree(inputPackageJson);
        for (String field : FORBIDDEN_FIELDS) {
            if (root.has(field)) {
                throw AgentInvocationException.unrecoverable(
                        "评审输入包包含禁止字段 " + field + "，违反编写与评审隔离", null);
            }
        }
    }
}

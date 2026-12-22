package io.throughline.agentcontext;

/**
 * 上下文条目类型（技术方案 §9.4）。
 *
 * <p>只记录形成业务结果所需的内容：不保存模型私有思维链。
 */
public enum EntryType {

    /** 用户可见消息。 */
    USER_MESSAGE,

    /** Agent 输出。 */
    AGENT_OUTPUT,

    /** 必要摘要。 */
    SUMMARY,

    /** 工具调用请求。 */
    TOOL_CALL,

    /** 工具调用结果。 */
    TOOL_RESULT,

    /** 正式产物版本引用；大文档只存引用，恢复时按版本读取。 */
    ARTIFACT_REFERENCE,

    /** 运行事件（开始、成功、失败、超时、取消）。 */
    RUN_EVENT
}

package io.throughline.springai.knowledge;

/**
 * 知识检索失败（向量库或存储不可用）；调用方应降级为“无参考知识”，不得伪造引用。
 */
public final class KnowledgeRetrievalException extends RuntimeException {

    public KnowledgeRetrievalException(String message, Throwable cause) {
        super(message, cause);
    }
}

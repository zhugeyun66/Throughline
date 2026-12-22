package io.throughline.springai.knowledge;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 写入向量库的元数据键（过滤与引用定位用）。
 */
public final class KnowledgeMetadata {

    public static final String DOCUMENT_ID = "documentId";
    public static final String DOC_VERSION = "docVersion";
    public static final String INDEX_VERSION = "indexVersion";
    public static final String CHUNK_INDEX = "chunkIndex";
    public static final String CITATION_ID = "citationId";
    public static final String CHAR_START = "charStart";
    public static final String CHAR_END = "charEnd";
    public static final String PROJECT_SCOPE = "projectScope";
    public static final String CLASSIFICATION = "classification";
    public static final String APPROVAL_STATUS = "approvalStatus";

    private KnowledgeMetadata() {
    }

    static Map<String, Object> of(
            String citationId, KnowledgeDocument document, int indexVersion, int chunkIndex, int charStart, int charEnd) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put(DOCUMENT_ID, document.id());
        metadata.put(DOC_VERSION, document.version());
        metadata.put(INDEX_VERSION, indexVersion);
        metadata.put(CHUNK_INDEX, chunkIndex);
        metadata.put(CITATION_ID, citationId);
        metadata.put(CHAR_START, charStart);
        metadata.put(CHAR_END, charEnd);
        metadata.put(PROJECT_SCOPE, document.projectScope());
        metadata.put(CLASSIFICATION, document.classification().name());
        metadata.put(APPROVAL_STATUS, document.approvalStatus().name());
        return metadata;
    }
}

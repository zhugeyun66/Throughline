package io.throughline.springai.knowledge;

import java.util.List;
import java.util.Optional;

/**
 * 知识文档与切片存储端口。
 */
public interface KnowledgeRepository {

    /** 按文档编号读取。 */
    Optional<KnowledgeDocument> find(String documentId);

    /** 全部文档，按编号排序。 */
    List<KnowledgeDocument> findAll();

    /** 保存或更新文档元数据与正文。 */
    void saveDocument(KnowledgeDocument document);

    /** 替换某文档的全部切片：先删除旧切片，再写入给定版本切片。 */
    void replaceChunks(String documentId, int indexVersion, List<KnowledgeChunk> chunks);

    /** 删除某文档的全部切片。 */
    void deleteChunks(String documentId);

    /** 读取某文档指定索引版本的切片，按切片序号排序。 */
    List<KnowledgeChunk> findChunks(String documentId, int indexVersion);
}

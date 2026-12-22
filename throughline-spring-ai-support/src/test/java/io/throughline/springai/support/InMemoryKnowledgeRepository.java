package io.throughline.springai.support;

import io.throughline.springai.knowledge.KnowledgeChunk;
import io.throughline.springai.knowledge.KnowledgeDocument;
import io.throughline.springai.knowledge.KnowledgeRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/** 内存知识仓库：与 JDBC 实现保持相同语义，用于单元测试。 */
public final class InMemoryKnowledgeRepository implements KnowledgeRepository {

    private final Map<String, KnowledgeDocument> documents = new TreeMap<>();
    private final Map<String, List<KnowledgeChunk>> chunks = new LinkedHashMap<>();

    @Override
    public Optional<KnowledgeDocument> find(String documentId) {
        return Optional.ofNullable(documents.get(documentId));
    }

    @Override
    public List<KnowledgeDocument> findAll() {
        return List.copyOf(documents.values());
    }

    @Override
    public void saveDocument(KnowledgeDocument document) {
        documents.put(document.id(), document);
    }

    @Override
    public void replaceChunks(String documentId, int indexVersion, List<KnowledgeChunk> newChunks) {
        for (KnowledgeChunk chunk : newChunks) {
            if (chunk.indexVersion() != indexVersion) {
                throw new IllegalArgumentException("切片索引版本与目标版本不一致");
            }
        }
        chunks.put(documentId, List.copyOf(newChunks));
    }

    @Override
    public void deleteChunks(String documentId) {
        chunks.remove(documentId);
    }

    @Override
    public List<KnowledgeChunk> findChunks(String documentId, int indexVersion) {
        return chunks.getOrDefault(documentId, List.of()).stream()
                .filter(chunk -> chunk.indexVersion() == indexVersion)
                .sorted(java.util.Comparator.comparingInt(KnowledgeChunk::chunkIndex))
                .toList();
    }

    public List<KnowledgeChunk> allChunks() {
        List<KnowledgeChunk> all = new ArrayList<>();
        chunks.values().forEach(all::addAll);
        return all;
    }
}

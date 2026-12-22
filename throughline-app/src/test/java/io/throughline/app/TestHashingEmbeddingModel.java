package io.throughline.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.AbstractEmbeddingModel;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

/** 确定性哈希 EmbeddingModel：离线验证 Spring AI VectorStore 与知识检索集成。 */
final class TestHashingEmbeddingModel extends AbstractEmbeddingModel {

    private final int dimensions;

    TestHashingEmbeddingModel(int dimensions) {
        this.dimensions = dimensions;
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        List<Embedding> embeddings = new ArrayList<>();
        List<String> instructions = request.getInstructions();
        for (int index = 0; index < instructions.size(); index++) {
            embeddings.add(new Embedding(embedText(instructions.get(index)), index));
        }
        return new EmbeddingResponse(embeddings);
    }

    @Override
    public float[] embed(Document document) {
        return embedText(document == null || document.getText() == null ? "" : document.getText());
    }

    @Override
    public float[] embed(String text) {
        return embedText(text == null ? "" : text);
    }

    @Override
    public int dimensions() {
        return dimensions;
    }

    private float[] embedText(String text) {
        float[] vector = new float[dimensions];
        String normalized = text.toLowerCase(Locale.ROOT);
        StringBuilder word = new StringBuilder();
        StringBuilder cjk = new StringBuilder();
        for (int i = 0; i < normalized.length(); i++) {
            char ch = normalized.charAt(i);
            if (Character.UnicodeScript.of(ch) == Character.UnicodeScript.HAN) {
                flush(word, vector);
                flush(cjk, vector);
                cjk.append(ch);
            } else if (Character.isLetterOrDigit(ch)) {
                flush(cjk, vector);
                word.append(ch);
            } else {
                flush(word, vector);
                flush(cjk, vector);
            }
        }
        flush(word, vector);
        flush(cjk, vector);
        double norm = 0.0;
        for (float value : vector) {
            norm += value * value;
        }
        if (norm > 0.0) {
            float scale = (float) (1.0 / Math.sqrt(norm));
            for (int i = 0; i < vector.length; i++) {
                vector[i] *= scale;
            }
        } else {
            vector[0] = 1.0f;
        }
        return vector;
    }

    private void flush(StringBuilder buffer, float[] vector) {
        if (buffer.length() == 0) {
            return;
        }
        String token = buffer.toString();
        vector[Math.floorMod(token.hashCode(), dimensions)] += 1.0f;
        for (int i = 0; i + 1 < token.length(); i++) {
            vector[Math.floorMod(token.substring(i, i + 2).hashCode(), dimensions)] += 1.0f;
        }
        buffer.setLength(0);
    }
}

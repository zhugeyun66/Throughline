package io.throughline.springai.support;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.AbstractEmbeddingModel;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

/**
 * 确定性哈希 EmbeddingModel：用于离线测试 Spring AI SimpleVectorStore 与知识检索链路。
 */
public final class HashingEmbeddingModel extends AbstractEmbeddingModel {

    private final int dimensions;

    public HashingEmbeddingModel(int dimensions) {
        if (dimensions < 1) {
            throw new IllegalArgumentException("dimensions 必须为正数");
        }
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
        for (String token : tokenize(normalized)) {
            int bucket = Math.floorMod(token.hashCode(), dimensions);
            vector[bucket] += 1.0f;
        }
        normalize(vector);
        if (isZero(vector)) {
            vector[0] = 1.0f;
        }
        return vector;
    }

    private static List<String> tokenize(String text) {
        List<String> tokens = new ArrayList<>();
        StringBuilder word = new StringBuilder();
        StringBuilder cjk = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (isCjk(ch)) {
                flush(word, tokens);
                flush(cjk, tokens);
                cjk.append(ch);
            } else if (Character.isLetterOrDigit(ch)) {
                flush(cjk, tokens);
                word.append(ch);
            } else {
                flush(word, tokens);
                flush(cjk, tokens);
            }
        }
        flush(word, tokens);
        flush(cjk, tokens);
        if (tokens.isEmpty()) {
            tokens.add(text);
        }
        return tokens;
    }

    private static void flush(StringBuilder buffer, List<String> tokens) {
        if (buffer.length() > 0) {
            String token = buffer.toString();
            tokens.add(token);
            for (int i = 0; i + 1 < token.length(); i++) {
                tokens.add(token.substring(i, i + 2));
            }
            buffer.setLength(0);
        }
    }

    private static boolean isCjk(char ch) {
        return Character.UnicodeScript.of(ch) == Character.UnicodeScript.HAN;
    }

    private static void normalize(float[] vector) {
        double norm = 0.0;
        for (float value : vector) {
            norm += value * value;
        }
        if (norm == 0.0) {
            return;
        }
        float scale = (float) (1.0 / Math.sqrt(norm));
        for (int i = 0; i < vector.length; i++) {
            vector[i] *= scale;
        }
    }

    private static boolean isZero(float[] vector) {
        for (float value : vector) {
            if (value != 0.0f) {
                return false;
            }
        }
        return true;
    }
}

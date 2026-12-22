package io.throughline.springai.knowledge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class KnowledgeChunkerTest {

    @Test
    void splitsDeterministicallyWithExactOffsetsAndOverlap() {
        String content = "第一段说明账号登录失败锁定规则。\n第二段说明超时后的提示与重试方式。\n第三段说明审计日志与告警要求。";

        List<KnowledgeChunker.TextSlice> first = KnowledgeChunker.chunk(content, 24, 8);
        List<KnowledgeChunker.TextSlice> second = KnowledgeChunker.chunk(content, 24, 8);

        assertThat(first).isEqualTo(second);
        assertThat(first).hasSizeGreaterThan(1);
        for (KnowledgeChunker.TextSlice slice : first) {
            assertThat(slice.text()).isEqualTo(content.substring(slice.charStart(), slice.charEnd()));
            assertThat(slice.text()).isNotBlank();
        }
        assertThat(first.get(0).charStart()).isZero();
        assertThat(first.get(first.size() - 1).charEnd()).isEqualTo(content.length());
        // 相邻切片存在重叠
        assertThat(first.get(1).charStart()).isLessThan(first.get(0).charEnd());
    }

    @Test
    void breaksAtNewlineWhenAvailableAndHandlesWhitespaceOnlyContent() {
        String firstLine = "标题说明补充更多内容用于测试换行边界";
        String content = firstLine + "\n" + "a".repeat(60);
        List<KnowledgeChunker.TextSlice> slices = KnowledgeChunker.chunk(content, 30, 5);

        assertThat(slices.get(0).text()).isEqualTo(firstLine);
        assertThat(slices.get(0).charEnd()).isEqualTo(firstLine.length());

        assertThat(KnowledgeChunker.chunk("   \n\t  ", 20, 0)).isEmpty();
        assertThat(KnowledgeChunker.chunk("短文本", 20, 0)).singleElement().satisfies(slice -> {
            assertThat(slice.charStart()).isZero();
            assertThat(slice.charEnd()).isEqualTo(3);
        });
    }

    @Test
    void handlesSmallChunksWithMaximumOverlapWithoutInfiniteLoop() {
        String content = "abcdefghij";
        List<KnowledgeChunker.TextSlice> slices = KnowledgeChunker.chunk(content, 4, 3);
        assertThat(slices).isNotEmpty();
        assertThat(slices.get(0).text()).isEqualTo("abcd");
        for (KnowledgeChunker.TextSlice slice : slices) {
            assertThat(slice.text()).isEqualTo(content.substring(slice.charStart(), slice.charEnd()));
        }
        assertThat(slices.get(slices.size() - 1).charEnd()).isEqualTo(content.length());
        assertThat(KnowledgeChunker.chunk("abcdefghij", 1, 0)).hasSize(10);
        assertThat(new ArrayList<>(slices)).isSortedAccordingTo(
                (left, right) -> Integer.compare(left.charStart(), right.charStart()));
    }

    @Test
    void validatesArguments() {
        assertThatThrownBy(() -> KnowledgeChunker.chunk(null, 10, 0)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> KnowledgeChunker.chunk("abc", 0, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> KnowledgeChunker.chunk("abc", 10, -1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> KnowledgeChunker.chunk("abc", 10, 10)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new KnowledgeChunker.TextSlice(0, 0, ""))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new KnowledgeChunker.TextSlice(-1, 1, "x"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new KnowledgeChunker.TextSlice(0, 1, null)).isInstanceOf(NullPointerException.class);
    }
}

package com.inquiroai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.inquiroai.dto.DocumentChunk;
import com.inquiroai.dto.DocumentUnit;
import java.util.List;
import org.junit.jupiter.api.Test;

class DocumentChunkerTest {

    private final DocumentChunker chunker = new DocumentChunker();

    @Test
    void chunksLongTextWithOverlapAndNeverCrossesUnitBoundaries() {
        String longText = "A".repeat(800);
        List<DocumentUnit> units = List.of(
                new DocumentUnit("guide.pdf", "page 1", longText),
                new DocumentUnit("guide.pdf", "page 2", "Short page two text.")
        );

        List<DocumentChunk> chunks = chunker.chunk(units, 700, 100);

        assertThat(chunks).hasSize(3);
        assertThat(chunks.get(0).source()).isEqualTo("page 1");
        assertThat(chunks.get(0).text()).hasSize(700);
        assertThat(chunks.get(1).source()).isEqualTo("page 1");
        assertThat(chunks.get(1).text()).hasSize(200);
        assertThat(chunks.get(2).source()).isEqualTo("page 2");
        assertThat(chunks.get(2).text()).isEqualTo("Short page two text.");
    }

    @Test
    void rejectsInvalidChunkOverlap() {
        List<DocumentUnit> units = List.of(new DocumentUnit("a.pdf", "page 1", "hello"));
        assertThatThrownBy(() -> chunker.chunk(units, 100, 100))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

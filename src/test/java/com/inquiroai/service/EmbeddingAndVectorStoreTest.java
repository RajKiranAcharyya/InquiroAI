package com.inquiroai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.inquiroai.dto.ChunkMatch;
import com.inquiroai.dto.DocumentChunk;
import java.util.List;
import org.junit.jupiter.api.Test;

class EmbeddingAndVectorStoreTest {

    @Test
    void embedsLocallyWithMiniLmAndRanksSemanticallyClosestChunkFirst() throws Exception {
        try (MiniLmEmbeddingService embeddingService = new MiniLmEmbeddingService(new ObjectMapper())) {

            List<DocumentChunk> chunks = List.of(
                    new DocumentChunk("biology.pdf", "page 4", "Photosynthesis converts sunlight into chemical energy inside plant chloroplasts."),
                    new DocumentChunk("nist.pdf", "page 10", "The six core functions in the NIST Cybersecurity Framework 2.0 are Govern, Identify, Protect, Detect, Respond, and Recover."),
                    new DocumentChunk("cooking.docx", "paragraph 2", "Simmer tomatoes with garlic and olive oil for twenty minutes to prepare marinara sauce.")
            );

            List<float[]> vectors = embeddingService.embedAll(chunks.stream().map(DocumentChunk::text).toList());
            assertThat(vectors).hasSize(3);
            assertThat(vectors.get(0)).hasSize(384);

            InMemoryVectorStore store = new InMemoryVectorStore(chunks, vectors);
            float[] query = embeddingService.embed("What are the core functions of NIST CSF 2.0?");

            List<ChunkMatch> matches = store.search(query, 2);

            assertThat(matches).hasSize(2);
            assertThat(matches.get(0).file()).isEqualTo("nist.pdf");
            assertThat(matches.get(0).source()).isEqualTo("page 10");
            assertThat(matches.get(0).distance()).isBetween(0.0, 0.7);
            assertThat(matches.get(0).distance()).isLessThan(matches.get(1).distance());
        }
    }
}

package com.inquiroai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.inquiroai.service.BertWordPieceTokenizer.EncodedBatch;
import java.io.InputStream;
import java.util.List;
import org.junit.jupiter.api.Test;

class BertWordPieceTokenizerTest {

    @Test
    void tokenizesAccentsPunctuationAndPadsBatchesWithClsAndSep() throws Exception {
        try (InputStream stream = getClass().getClassLoader().getResourceAsStream("all-minilm-l6-v2-tokenizer.json")) {
            assertThat(stream).isNotNull();
            BertWordPieceTokenizer tokenizer = new BertWordPieceTokenizer(stream, new ObjectMapper(), 16);

            List<Integer> single = tokenizer.encodeSingle("Café, NIST-2.0!");
            assertThat(single.get(0)).isEqualTo(101); // [CLS]
            assertThat(single.get(single.size() - 1)).isEqualTo(102); // [SEP]
            assertThat(single).doesNotContain(100); // all known tokens including normalized "cafe"

            EncodedBatch batch = tokenizer.encodeBatch(List.of("hi", "a very long sentence with enough tokens to truncate cleanly at max length"));
            assertThat(batch.inputIds()).hasDimensions(2, 16);
            assertThat(batch.attentionMask()[0][0]).isEqualTo(1L);
            assertThat(batch.attentionMask()[0][3]).isEqualTo(0L);
            assertThat(batch.inputIds()[1][15]).isEqualTo(102L); // truncated with trailing [SEP]
        }
    }
}

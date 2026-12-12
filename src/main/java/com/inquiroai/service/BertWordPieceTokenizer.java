package com.inquiroai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure-Java BERT WordPiece tokenizer reading HuggingFace tokenizer.json directly
 * without native JNI dependencies.
 */
public class BertWordPieceTokenizer {

    private static final int DEFAULT_MAX_CHARS_PER_WORD = 100;

    private final Map<String, Integer> vocab;
    private final int padId;
    private final int unkId;
    private final int clsId;
    private final int sepId;
    private final String subwordPrefix;
    private final int maxCharsPerWord;
    private final int maxSequenceLength;

    public BertWordPieceTokenizer(InputStream tokenizerJsonStream, ObjectMapper objectMapper, int maxSequenceLength)
            throws IOException {
        JsonNode root = objectMapper.readTree(tokenizerJsonStream);
        JsonNode modelNode = root.path("model");
        JsonNode vocabNode = modelNode.path("vocab");
        if (!vocabNode.isObject()) {
            throw new IllegalStateException("Tokenizer JSON does not contain model.vocab object.");
        }

        Map<String, Integer> loadedVocab = new HashMap<>(vocabNode.size() * 2);
        Iterator<Map.Entry<String, JsonNode>> fields = vocabNode.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            loadedVocab.put(entry.getKey(), entry.getValue().asInt());
        }

        this.vocab = Map.copyOf(loadedVocab);
        this.subwordPrefix = modelNode.path("continuing_subword_prefix").asText("##");
        this.maxCharsPerWord = modelNode.path("max_input_chars_per_word").asInt(DEFAULT_MAX_CHARS_PER_WORD);
        this.padId = this.vocab.getOrDefault("[PAD]", 0);
        this.unkId = this.vocab.getOrDefault(modelNode.path("unk_token").asText("[UNK]"), 100);
        this.clsId = this.vocab.getOrDefault("[CLS]", 101);
        this.sepId = this.vocab.getOrDefault("[SEP]", 102);
        this.maxSequenceLength = Math.max(8, maxSequenceLength);
    }

    public record EncodedBatch(long[][] inputIds, long[][] attentionMask, long[][] tokenTypeIds) {
    }

    public List<Integer> encodeSingle(String text) {
        String normalized = normalize(text == null ? "" : text);
        List<String> preTokens = preTokenize(normalized);

        int maxContentTokens = maxSequenceLength - 2;
        List<Integer> ids = new ArrayList<>(Math.min(maxSequenceLength, preTokens.size() + 2));
        ids.add(clsId);

        for (String token : preTokens) {
            List<Integer> pieces = wordPieceTokenize(token);
            for (int pieceId : pieces) {
                if (ids.size() - 1 >= maxContentTokens) {
                    ids.add(sepId);
                    return ids;
                }
                ids.add(pieceId);
            }
        }
        ids.add(sepId);
        return ids;
    }

    public EncodedBatch encodeBatch(List<String> texts) {
        List<List<Integer>> encoded = new ArrayList<>(texts.size());
        int maxLen = 0;
        for (String text : texts) {
            List<Integer> ids = encodeSingle(text);
            encoded.add(ids);
            if (ids.size() > maxLen) {
                maxLen = ids.size();
            }
        }
        maxLen = Math.max(maxLen, 2);

        int batchSize = texts.size();
        long[][] inputIds = new long[batchSize][maxLen];
        long[][] attentionMask = new long[batchSize][maxLen];
        long[][] tokenTypeIds = new long[batchSize][maxLen];

        for (int b = 0; b < batchSize; b++) {
            List<Integer> seq = encoded.get(b);
            for (int t = 0; t < maxLen; t++) {
                if (t < seq.size()) {
                    inputIds[b][t] = seq.get(t);
                    attentionMask[b][t] = 1L;
                } else {
                    inputIds[b][t] = padId;
                    attentionMask[b][t] = 0L;
                }
                tokenTypeIds[b][t] = 0L;
            }
        }
        return new EncodedBatch(inputIds, attentionMask, tokenTypeIds);
    }

    private List<Integer> wordPieceTokenize(String token) {
        if (token.length() > maxCharsPerWord) {
            return List.of(unkId);
        }
        List<Integer> subIds = new ArrayList<>();
        int start = 0;
        while (start < token.length()) {
            int end = token.length();
            Integer matchedId = null;
            while (start < end) {
                String candidate = token.substring(start, end);
                if (start > 0) {
                    candidate = subwordPrefix + candidate;
                }
                Integer id = vocab.get(candidate);
                if (id != null) {
                    matchedId = id;
                    break;
                }
                end--;
            }
            if (matchedId == null) {
                return List.of(unkId);
            }
            subIds.add(matchedId);
            start = end;
        }
        return subIds;
    }

    private static String normalize(String text) {
        StringBuilder cleaned = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == 0 || cp == 0xFFFD || isControl(cp)) {
                continue;
            }
            if (isWhitespace(cp)) {
                cleaned.append(' ');
            } else if (isChineseChar(cp)) {
                cleaned.append(' ').appendCodePoint(cp).append(' ');
            } else {
                cleaned.appendCodePoint(cp);
            }
        }

        String lowered = cleaned.toString().toLowerCase(Locale.ROOT);
        String decomposed = Normalizer.normalize(lowered, Normalizer.Form.NFD);
        StringBuilder stripped = new StringBuilder(decomposed.length());
        for (int i = 0; i < decomposed.length(); ) {
            int cp = decomposed.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.getType(cp) != Character.NON_SPACING_MARK) {
                stripped.appendCodePoint(cp);
            }
        }
        return stripped.toString();
    }

    private static List<String> preTokenize(String normalized) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < normalized.length(); ) {
            int cp = normalized.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isWhitespace(cp)) {
                if (!current.isEmpty()) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            } else if (isPunctuation(cp)) {
                if (!current.isEmpty()) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
                tokens.add(new String(Character.toChars(cp)));
            } else {
                current.appendCodePoint(cp);
            }
        }
        if (!current.isEmpty()) {
            tokens.add(current.toString());
        }
        return tokens;
    }

    private static boolean isControl(int cp) {
        if (cp == '\t' || cp == '\n' || cp == '\r') {
            return false;
        }
        int type = Character.getType(cp);
        return type == Character.CONTROL || type == Character.FORMAT;
    }

    private static boolean isWhitespace(int cp) {
        return cp == ' ' || cp == '\t' || cp == '\n' || cp == '\r' || Character.isSpaceChar(cp);
    }

    private static boolean isPunctuation(int cp) {
        if ((cp >= 33 && cp <= 47) || (cp >= 58 && cp <= 64)
                || (cp >= 91 && cp <= 96) || (cp >= 123 && cp <= 126)) {
            return true;
        }
        int type = Character.getType(cp);
        return type == Character.CONNECTOR_PUNCTUATION
                || type == Character.DASH_PUNCTUATION
                || type == Character.START_PUNCTUATION
                || type == Character.END_PUNCTUATION
                || type == Character.INITIAL_QUOTE_PUNCTUATION
                || type == Character.FINAL_QUOTE_PUNCTUATION
                || type == Character.OTHER_PUNCTUATION
                || type == Character.MATH_SYMBOL
                || type == Character.CURRENCY_SYMBOL
                || type == Character.MODIFIER_SYMBOL
                || type == Character.OTHER_SYMBOL;
    }

    private static boolean isChineseChar(int cp) {
        return (cp >= 0x4E00 && cp <= 0x9FFF)
                || (cp >= 0x3400 && cp <= 0x4DBF)
                || (cp >= 0x20000 && cp <= 0x2A6DF)
                || (cp >= 0x2A700 && cp <= 0x2B73F)
                || (cp >= 0x2B740 && cp <= 0x2B81F)
                || (cp >= 0x2B820 && cp <= 0x2CEAF)
                || (cp >= 0xF900 && cp <= 0xFAFF)
                || (cp >= 0x2F800 && cp <= 0x2FA1F);
    }
}

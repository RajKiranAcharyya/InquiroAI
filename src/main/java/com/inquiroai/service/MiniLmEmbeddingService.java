package com.inquiroai.service;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.inquiroai.service.BertWordPieceTokenizer.EncodedBatch;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Service;

/**
 * Local in-process All-MiniLM-L6-v2 ONNX embedding provider using a pure-Java
 * WordPiece tokenizer and Microsoft ONNX Runtime (mean pooling + L2 normalization).
 */
@Service
public class MiniLmEmbeddingService implements EmbeddingProvider, DisposableBean, AutoCloseable {

    private static final String MODEL_RESOURCE = "all-minilm-l6-v2.onnx";
    private static final String TOKENIZER_RESOURCE = "all-minilm-l6-v2-tokenizer.json";
    private static final int MAX_SEQUENCE_LENGTH = 256;
    private static final int BATCH_SIZE = 32;

    private final OrtEnvironment environment;
    private final OrtSession session;
    private final BertWordPieceTokenizer tokenizer;

    public MiniLmEmbeddingService(ObjectMapper objectMapper) {
        try (InputStream modelStream = getRequiredResource(MODEL_RESOURCE);
             InputStream tokenizerStream = getRequiredResource(TOKENIZER_RESOURCE)) {
            this.environment = OrtEnvironment.getEnvironment();
            byte[] modelBytes = modelStream.readAllBytes();
            this.session = environment.createSession(modelBytes);
            this.tokenizer = new BertWordPieceTokenizer(tokenizerStream, objectMapper, MAX_SEQUENCE_LENGTH);
        } catch (IOException | OrtException ex) {
            throw new IllegalStateException("Failed to initialize local All-MiniLM-L6-v2 embedding model.", ex);
        }
    }

    @Override
    public float[] embed(String text) {
        return embedAll(List.of(text)).get(0);
    }

    @Override
    public List<float[]> embedAll(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return List.of();
        }
        List<float[]> vectors = new ArrayList<>(texts.size());
        for (int start = 0; start < texts.size(); start += BATCH_SIZE) {
            int end = Math.min(texts.size(), start + BATCH_SIZE);
            List<String> batch = texts.subList(start, end);
            vectors.addAll(encodeBatch(batch));
        }
        return vectors;
    }

    private List<float[]> encodeBatch(List<String> batch) {
        EncodedBatch encoded = tokenizer.encodeBatch(batch);
        try (OnnxTensor inputIdsTensor = OnnxTensor.createTensor(environment, encoded.inputIds());
             OnnxTensor attentionMaskTensor = OnnxTensor.createTensor(environment, encoded.attentionMask());
             OnnxTensor tokenTypeIdsTensor = OnnxTensor.createTensor(environment, encoded.tokenTypeIds());
             OrtSession.Result result = session.run(Map.of(
                     "input_ids", inputIdsTensor,
                     "attention_mask", attentionMaskTensor,
                     "token_type_ids", tokenTypeIdsTensor
             ))) {
            float[][][] hiddenStates = (float[][][]) result.get(0).getValue();
            return meanPoolAndNormalize(hiddenStates, encoded.attentionMask());
        } catch (OrtException ex) {
            throw new IllegalStateException("Failed to run local embedding inference.", ex);
        }
    }

    private static List<float[]> meanPoolAndNormalize(float[][][] hiddenStates, long[][] attentionMask) {
        List<float[]> pooled = new ArrayList<>(hiddenStates.length);
        for (int b = 0; b < hiddenStates.length; b++) {
            float[][] seq = hiddenStates[b];
            int dims = seq[0].length;
            double[] sum = new double[dims];
            long activeTokens = 0;

            for (int t = 0; t < seq.length; t++) {
                if (attentionMask[b][t] == 1L) {
                    activeTokens++;
                    float[] tokenVec = seq[t];
                    for (int d = 0; d < dims; d++) {
                        sum[d] += tokenVec[d];
                    }
                }
            }

            double denom = activeTokens > 0 ? activeTokens : 1.0;
            double normSq = 0.0;
            for (int d = 0; d < dims; d++) {
                sum[d] /= denom;
                normSq += sum[d] * sum[d];
            }

            double norm = normSq > 0.0 ? Math.sqrt(normSq) : 1.0;
            float[] vector = new float[dims];
            for (int d = 0; d < dims; d++) {
                vector[d] = (float) (sum[d] / norm);
            }
            pooled.add(vector);
        }
        return pooled;
    }

    private static InputStream getRequiredResource(String resourceName) {
        InputStream stream = MiniLmEmbeddingService.class.getClassLoader().getResourceAsStream(resourceName);
        if (stream == null) {
            throw new IllegalStateException("Missing classpath resource: " + resourceName);
        }
        return stream;
    }

    @Override
    public void destroy() throws Exception {
        close();
    }

    @Override
    public void close() throws Exception {
        session.close();
    }
}

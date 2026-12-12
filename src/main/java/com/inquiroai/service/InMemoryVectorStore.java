package com.inquiroai.service;

import com.inquiroai.dto.ChunkMatch;
import com.inquiroai.dto.DocumentChunk;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Thread-safe per-session cosine vector store mirroring Chroma cosine distance (1 - similarity).
 */
public class InMemoryVectorStore {

    private record Entry(DocumentChunk chunk, float[] normalizedVector) {
    }

    private final List<Entry> entries;

    public InMemoryVectorStore(List<DocumentChunk> chunks, List<float[]> embeddings) {
        if (chunks.size() != embeddings.size()) {
            throw new IllegalArgumentException("Chunk count must match embedding count.");
        }
        List<Entry> built = new ArrayList<>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            built.add(new Entry(chunks.get(i), normalize(embeddings.get(i))));
        }
        this.entries = List.copyOf(built);
    }

    public int size() {
        return entries.size();
    }

    public List<ChunkMatch> search(float[] queryEmbedding, int topK) {
        if (entries.isEmpty() || topK <= 0) {
            return List.of();
        }
        float[] queryNorm = normalize(queryEmbedding);
        List<ChunkMatch> scored = new ArrayList<>(entries.size());
        for (Entry entry : entries) {
            double similarity = dotProduct(queryNorm, entry.normalizedVector());
            // Clamp distance to [0.0, 2.0] to prevent tiny floating-point overshoot.
            double distance = Math.max(0.0, Math.min(2.0, 1.0 - similarity));
            scored.add(new ChunkMatch(
                    entry.chunk().text(),
                    entry.chunk().file(),
                    entry.chunk().source(),
                    distance
            ));
        }

        scored.sort(Comparator.comparingDouble(ChunkMatch::distance));
        int limit = Math.min(topK, scored.size());
        return List.copyOf(scored.subList(0, limit));
    }

    private static float[] normalize(float[] vector) {
        double sumSquares = 0.0;
        for (float v : vector) {
            sumSquares += (double) v * v;
        }
        if (sumSquares == 0.0) {
            return vector.clone();
        }
        double norm = Math.sqrt(sumSquares);
        float[] normalized = new float[vector.length];
        for (int i = 0; i < vector.length; i++) {
            normalized[i] = (float) (vector[i] / norm);
        }
        return normalized;
    }

    private static double dotProduct(float[] a, float[] b) {
        if (a.length != b.length) {
            throw new IllegalArgumentException("Embedding dimensions do not match: " + a.length + " vs " + b.length);
        }
        double sum = 0.0;
        for (int i = 0; i < a.length; i++) {
            sum += (double) a[i] * b[i];
        }
        return sum;
    }
}

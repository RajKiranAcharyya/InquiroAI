package com.inquiroai.service;

import java.util.List;

/**
 * Abstraction for producing dense text embeddings.
 */
public interface EmbeddingProvider {

    float[] embed(String text);

    List<float[]> embedAll(List<String> texts);
}

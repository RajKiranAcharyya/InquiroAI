package com.inquiroai.service;

/**
 * Abstraction for generating grounded completions from a prompt.
 */
public interface LlmClient {

    String generate(String prompt);

    String getModelId();

    boolean isConfigured();
}

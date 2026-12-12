package com.inquiroai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Typed configuration properties for Groq API integration and RAG retrieval settings.
 */
@ConfigurationProperties(prefix = "inquiro")
public class InquiroProperties {

    private Groq groq = new Groq();
    private Rag rag = new Rag();

    public Groq getGroq() {
        return groq;
    }

    public void setGroq(Groq groq) {
        this.groq = groq;
    }

    public Rag getRag() {
        return rag;
    }

    public void setRag(Rag rag) {
        this.rag = rag;
    }

    public static class Groq {
        private String apiKey = "";
        private String modelId = "openai/gpt-oss-120b";
        private String baseUrl = "https://api.groq.com/openai/v1";
        private int timeoutSeconds = 45;
        private double temperature = 0.2;

        public String getApiKey() {
            return apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey;
        }

        public String getModelId() {
            return modelId;
        }

        public void setModelId(String modelId) {
            this.modelId = modelId;
        }

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public int getTimeoutSeconds() {
            return timeoutSeconds;
        }

        public void setTimeoutSeconds(int timeoutSeconds) {
            this.timeoutSeconds = timeoutSeconds;
        }

        public double getTemperature() {
            return temperature;
        }

        public void setTemperature(double temperature) {
            this.temperature = temperature;
        }
    }

    public static class Rag {
        private int chunkSize = 700;
        private int chunkOverlap = 100;
        private int topK = 4;
        private String refusalSentence = "I could not find this in the documents.";

        public int getChunkSize() {
            return chunkSize;
        }

        public void setChunkSize(int chunkSize) {
            this.chunkSize = chunkSize;
        }

        public int getChunkOverlap() {
            return chunkOverlap;
        }

        public void setChunkOverlap(int chunkOverlap) {
            this.chunkOverlap = chunkOverlap;
        }

        public int getTopK() {
            return topK;
        }

        public void setTopK(int topK) {
            this.topK = topK;
        }

        public String getRefusalSentence() {
            return refusalSentence;
        }

        public void setRefusalSentence(String refusalSentence) {
            this.refusalSentence = refusalSentence;
        }
    }
}

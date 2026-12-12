package com.inquiroai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.inquiroai.config.InquiroProperties;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * Calls the Groq OpenAI-compatible Chat Completions endpoint.
 */
@Service
public class GroqClientService implements LlmClient {

    private final InquiroProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public GroqClientService(InquiroProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
    }

    @Override
    public String getModelId() {
        String configured = properties.getGroq().getModelId();
        return (configured == null || configured.isBlank()) ? "openai/gpt-oss-120b" : configured.trim();
    }

    @Override
    public boolean isConfigured() {
        String apiKey = properties.getGroq().getApiKey();
        return apiKey != null && !apiKey.isBlank();
    }

    @Override
    public String generate(String prompt) {
        String apiKey = properties.getGroq().getApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            throw new BadRequestException("Create a .env file or set GROQ_API_KEY before asking questions.");
        }

        String baseUrl = properties.getGroq().getBaseUrl();
        if (baseUrl == null || baseUrl.isBlank()) {
            baseUrl = "https://api.groq.com/openai/v1";
        }
        String endpoint = baseUrl.replaceAll("/+$", "") + "/chat/completions";
        int timeoutSeconds = Math.max(5, properties.getGroq().getTimeoutSeconds());

        Map<String, Object> payload = Map.of(
                "model", getModelId(),
                "messages", List.of(Map.of("role", "user", "content", prompt)),
                "temperature", properties.getGroq().getTemperature()
        );

        String requestBody;
        try {
            requestBody = objectMapper.writeValueAsString(payload);
        } catch (IOException ex) {
            throw new LlmUpstreamException("Failed to serialize Groq request payload.", ex);
        }

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header("Authorization", "Bearer " + apiKey.trim())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (HttpTimeoutException ex) {
            throw new LlmUpstreamException(
                    "Groq did not respond within " + timeoutSeconds + " seconds. Check your connection and try again.",
                    ex
            );
        } catch (IOException ex) {
            throw new LlmUpstreamException(
                    "Could not connect to Groq API. Check your internet connection and try again.",
                    ex
            );
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new LlmUpstreamException("Groq request was interrupted.", ex);
        }

        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            String errorDetail = extractErrorMessage(response.body());
            throw new LlmUpstreamException(
                    "Groq request failed (HTTP " + response.statusCode() + "): " + errorDetail
            );
        }

        String content = extractCompletionContent(response.body());
        if (content == null || content.isBlank()) {
            throw new LlmUpstreamException("Groq returned an empty answer. Please try again.");
        }
        return content.trim();
    }

    private String extractCompletionContent(String body) {
        try {
            JsonNode root = objectMapper.readTree(body);
            JsonNode choices = root.path("choices");
            if (!choices.isArray() || choices.isEmpty()) {
                return null;
            }
            JsonNode contentNode = choices.get(0).path("message").path("content");
            return contentNode.isMissingNode() || contentNode.isNull() ? null : contentNode.asText();
        } catch (IOException ex) {
            throw new LlmUpstreamException("Groq returned malformed JSON.", ex);
        }
    }

    private String extractErrorMessage(String body) {
        if (body == null || body.isBlank()) {
            return "Empty error response";
        }
        try {
            JsonNode root = objectMapper.readTree(body);
            JsonNode messageNode = root.path("error").path("message");
            if (!messageNode.isMissingNode() && !messageNode.asText().isBlank()) {
                return messageNode.asText();
            }
        } catch (IOException ignored) {
            // Fall through to raw excerpt below.
        }
        String compact = body.replaceAll("\\s+", " ").trim();
        return compact.length() > 300 ? compact.substring(0, 300) + "..." : compact;
    }
}

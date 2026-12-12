package com.inquiroai.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record HealthResponse(
        String status,
        String model,
        @JsonProperty("api_key_configured") boolean apiKeyConfigured
) {
}

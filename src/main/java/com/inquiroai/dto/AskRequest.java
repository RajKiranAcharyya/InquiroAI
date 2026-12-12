package com.inquiroai.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;

public record AskRequest(
        @JsonProperty("session_id") @JsonAlias("sessionId") String sessionId,
        String question
) {
}

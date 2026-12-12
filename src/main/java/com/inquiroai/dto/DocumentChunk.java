package com.inquiroai.dto;

public record DocumentChunk(
        String file,
        String source,
        String text
) {
}

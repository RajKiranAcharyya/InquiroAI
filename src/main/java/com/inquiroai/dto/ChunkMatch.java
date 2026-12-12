package com.inquiroai.dto;

public record ChunkMatch(
        String text,
        String file,
        String source,
        double distance
) {
}

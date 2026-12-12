package com.inquiroai.dto;

import java.util.List;

public record AskResponse(
        String answer,
        List<SourceReference> sources,
        List<ChunkMatch> chunks
) {
}

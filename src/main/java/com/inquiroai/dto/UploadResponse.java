package com.inquiroai.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record UploadResponse(
        @JsonProperty("session_id") String sessionId,
        @JsonProperty("upload_signature") String uploadSignature,
        List<FileSummary> files,
        @JsonProperty("file_count") int fileCount,
        @JsonProperty("unit_count") int unitCount,
        @JsonProperty("chunk_count") int chunkCount,
        String message
) {
}

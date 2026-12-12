package com.inquiroai.service;

import com.inquiroai.dto.DocumentChunk;
import com.inquiroai.dto.DocumentUnit;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Splits extracted document units into overlapping character chunks without
 * crossing page, slide, paragraph, or table-row boundaries.
 */
@Component
public class DocumentChunker {

    public List<DocumentChunk> chunk(List<DocumentUnit> units, int chunkSize, int chunkOverlap) {
        int stepSize = chunkSize - chunkOverlap;
        if (stepSize <= 0) {
            throw new IllegalArgumentException("Chunk size must be larger than chunk overlap.");
        }

        List<DocumentChunk> chunks = new ArrayList<>();
        for (DocumentUnit unit : units) {
            String text = unit.text() == null ? "" : unit.text().trim();
            if (text.isEmpty()) {
                continue;
            }
            for (int start = 0; start < text.length(); start += stepSize) {
                int end = Math.min(text.length(), start + chunkSize);
                String chunkText = text.substring(start, end).trim();
                if (!chunkText.isEmpty()) {
                    chunks.add(new DocumentChunk(unit.file(), unit.source(), chunkText));
                }
                if (end >= text.length()) {
                    break;
                }
            }
        }
        return chunks;
    }
}

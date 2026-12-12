package com.inquiroai.controller;

import com.inquiroai.dto.AskRequest;
import com.inquiroai.dto.AskResponse;
import com.inquiroai.dto.HealthResponse;
import com.inquiroai.dto.UploadResponse;
import com.inquiroai.service.BadRequestException;
import com.inquiroai.service.DocumentExtractorService.UploadedFileData;
import com.inquiroai.service.LlmClient;
import com.inquiroai.service.QaEngineService;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * REST endpoints for document upload, grounded Q&A, session management, and health checks.
 */
@RestController
@RequestMapping("/api")
public class QaController {

    private final QaEngineService qaEngineService;
    private final LlmClient llmClient;

    public QaController(QaEngineService qaEngineService, LlmClient llmClient) {
        this.qaEngineService = qaEngineService;
        this.llmClient = llmClient;
    }

    @GetMapping("/health")
    public HealthResponse health() {
        return new HealthResponse("ok", llmClient.getModelId(), llmClient.isConfigured());
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UploadResponse uploadDocuments(
            @RequestParam("files") List<MultipartFile> files,
            @RequestParam(value = "session_id", required = false) String sessionId
    ) {
        if (files == null || files.isEmpty()) {
            throw new BadRequestException("Select at least one document to upload.");
        }

        List<UploadedFileData> uploadedFiles = new ArrayList<>(files.size());
        for (MultipartFile file : files) {
            if (file.isEmpty() && (file.getOriginalFilename() == null || file.getOriginalFilename().isBlank())) {
                continue;
            }
            try {
                uploadedFiles.add(new UploadedFileData(file.getOriginalFilename(), file.getBytes()));
            } catch (IOException ex) {
                throw new BadRequestException("Failed to read uploaded file bytes.", ex);
            }
        }

        return qaEngineService.indexDocuments(sessionId, uploadedFiles);
    }

    @PostMapping("/ask")
    public AskResponse askQuestion(@RequestBody AskRequest request) {
        if (request == null) {
            throw new BadRequestException("Enter a question before asking.");
        }
        return qaEngineService.askQuestion(request.sessionId(), request.question());
    }

    @DeleteMapping("/session/{sessionId}")
    public Map<String, String> clearSession(@PathVariable String sessionId) {
        qaEngineService.clearSession(sessionId);
        return Map.of("status", "cleared");
    }
}

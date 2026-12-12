package com.inquiroai.service;

import com.inquiroai.dto.FileSummary;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;

/**
 * Stores indexed document vector stores per session in memory with bounded capacity.
 */
@Service
public class SessionStoreService {

    private static final int MAX_SESSIONS = 100;

    public static final class DocumentSession {
        private final String sessionId;
        private final String uploadSignature;
        private final List<FileSummary> files;
        private final int unitCount;
        private final int chunkCount;
        private final InMemoryVectorStore vectorStore;
        private volatile Instant lastAccessed;

        public DocumentSession(
                String sessionId,
                String uploadSignature,
                List<FileSummary> files,
                int unitCount,
                int chunkCount,
                InMemoryVectorStore vectorStore
        ) {
            this.sessionId = sessionId;
            this.uploadSignature = uploadSignature;
            this.files = List.copyOf(files);
            this.unitCount = unitCount;
            this.chunkCount = chunkCount;
            this.vectorStore = vectorStore;
            this.lastAccessed = Instant.now();
        }

        public String getSessionId() {
            return sessionId;
        }

        public String getUploadSignature() {
            return uploadSignature;
        }

        public List<FileSummary> getFiles() {
            return files;
        }

        public int getUnitCount() {
            return unitCount;
        }

        public int getChunkCount() {
            return chunkCount;
        }

        public InMemoryVectorStore getVectorStore() {
            return vectorStore;
        }

        public Instant getLastAccessed() {
            return lastAccessed;
        }

        public void touch() {
            this.lastAccessed = Instant.now();
        }
    }

    private final Map<String, DocumentSession> sessions = new ConcurrentHashMap<>();

    public Optional<DocumentSession> find(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return Optional.empty();
        }
        DocumentSession session = sessions.get(sessionId);
        if (session != null) {
            session.touch();
        }
        return Optional.ofNullable(session);
    }

    public void save(DocumentSession session) {
        evictOldestIfNeeded(session.getSessionId());
        sessions.put(session.getSessionId(), session);
    }

    public void remove(String sessionId) {
        if (sessionId != null && !sessionId.isBlank()) {
            sessions.remove(sessionId);
        }
    }

    private void evictOldestIfNeeded(String incomingSessionId) {
        if (sessions.size() < MAX_SESSIONS || sessions.containsKey(incomingSessionId)) {
            return;
        }
        sessions.values().stream()
                .min(Comparator.comparing(DocumentSession::getLastAccessed))
                .map(DocumentSession::getSessionId)
                .ifPresent(sessions::remove);
    }
}

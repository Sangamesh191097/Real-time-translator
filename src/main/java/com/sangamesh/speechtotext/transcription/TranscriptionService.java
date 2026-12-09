package com.sangamesh.speechtotext.transcription;

import java.util.LinkedHashMap;

import org.springframework.stereotype.Service;

import com.sangamesh.speechtotext.common.BadRequestException;
import com.sangamesh.speechtotext.common.NotFoundException;

@Service
public class TranscriptionService {

    static final int MAX_LIMIT = 100;

    private final TranscriptionRepository repository;

    public TranscriptionService(TranscriptionRepository repository) {
        this.repository = repository;
    }

    public PageResponse<Transcription> list(String search, int page, int limit) {
        int safeLimit = Math.min(Math.max(limit, 1), MAX_LIMIT);
        int safePage = Math.max(page, 1);
        return new PageResponse<>(
                repository.findPage(search, safeLimit, (safePage - 1) * safeLimit),
                safePage, safeLimit, repository.count(search));
    }

    public TranscriptionStats stats() {
        return repository.stats();
    }

    public Transcription get(long id) {
        return repository.findById(id).orElseThrow(() -> notFound(id));
    }

    public Transcription create(CreateTranscriptionRequest req) {
        return repository.insert(
                req.title().trim(),
                req.content().trim(),
                req.language() == null ? "auto" : req.language(),
                req.engine() == null ? "manual" : req.engine(),
                req.durationMs() == null ? 0 : req.durationMs());
    }

    public Transcription update(long id, UpdateTranscriptionRequest req) {
        if (req.isEmpty()) {
            throw new BadRequestException("Nothing to update");
        }
        LinkedHashMap<String, Object> changes = new LinkedHashMap<>();
        if (req.title() != null) {
            changes.put("title", requireText(req.title(), "title"));
        }
        if (req.content() != null) {
            changes.put("content", requireText(req.content(), "content"));
        }
        if (req.language() != null) {
            changes.put("language", req.language());
        }
        if (req.engine() != null) {
            changes.put("engine", req.engine());
        }
        if (req.durationMs() != null) {
            changes.put("duration_ms", req.durationMs());
        }
        return repository.update(id, changes).orElseThrow(() -> notFound(id));
    }

    public void delete(long id) {
        if (!repository.delete(id)) {
            throw notFound(id);
        }
    }

    private static String requireText(String value, String field) {
        if (value.isBlank()) {
            throw new BadRequestException(field + " must not be blank");
        }
        return value.trim();
    }

    private static NotFoundException notFound(long id) {
        return new NotFoundException("Transcription " + id + " not found");
    }
}

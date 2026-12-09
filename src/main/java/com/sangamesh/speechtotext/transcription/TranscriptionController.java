package com.sangamesh.speechtotext.transcription;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;

/**
 * REST CRUD for the transcription history shown on the dashboard.
 * Constraint annotations on parameters use Spring 6.1+ built-in method validation.
 */
@RestController
@RequestMapping("/api/transcriptions")
public class TranscriptionController {

    private final TranscriptionService service;

    public TranscriptionController(TranscriptionService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<Transcription> list(
            @RequestParam(name = "q", required = false) String q,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "limit", defaultValue = "10") int limit) {
        return service.list(q, page, limit);
    }

    /** Totals for the dashboard header. Literal paths win over {id}, so this never hits get(). */
    @GetMapping("/stats")
    public TranscriptionStats stats() {
        return service.stats();
    }

    @GetMapping("/{id}")
    public Transcription get(@PathVariable("id") @Positive long id) {
        return service.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Transcription create(@Valid @RequestBody CreateTranscriptionRequest body) {
        return service.create(body);
    }

    @PutMapping("/{id}")
    public Transcription update(@PathVariable("id") @Positive long id,
                                @Valid @RequestBody UpdateTranscriptionRequest body) {
        return service.update(id, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") @Positive long id) {
        service.delete(id);
    }
}

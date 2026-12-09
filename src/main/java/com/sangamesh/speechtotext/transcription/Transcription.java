package com.sangamesh.speechtotext.transcription;

import java.time.OffsetDateTime;

/** One saved transcription (a row of the {@code transcriptions} table). */
public record Transcription(
        long id,
        String title,
        String content,
        String language,
        String engine,
        int durationMs,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {
}

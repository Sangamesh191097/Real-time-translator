package com.sangamesh.speechtotext.transcription;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Partial update: only the non-null fields are changed. */
public record UpdateTranscriptionRequest(
        @Size(max = 200) String title,
        @Size(max = 100_000) String content,
        @Pattern(regexp = "[A-Za-z-]{2,40}", message = "must be a language tag such as hi-IN or auto") String language,
        @Pattern(regexp = Engines.REGEX, message = "must be one of " + Engines.LIST) String engine,
        @Min(0) Integer durationMs) {

    boolean isEmpty() {
        return title == null && content == null && language == null && engine == null && durationMs == null;
    }
}

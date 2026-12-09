package com.sangamesh.speechtotext.transcription;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateTranscriptionRequest(
        @NotBlank @Size(max = 200) String title,
        @NotBlank @Size(max = 100_000) String content,
        @Pattern(regexp = "[A-Za-z-]{2,40}", message = "must be a language tag such as hi-IN or auto") String language,
        @Pattern(regexp = Engines.REGEX, message = "must be one of " + Engines.LIST) String engine,
        @Min(0) Integer durationMs) {
}

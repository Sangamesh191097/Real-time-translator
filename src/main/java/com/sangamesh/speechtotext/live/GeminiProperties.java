package com.sangamesh.speechtotext.live;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Settings for the Gemini Live API (see application.properties). */
@ConfigurationProperties(prefix = "gemini")
public record GeminiProperties(String apiKey, String model, String wsUrl, List<String> languageCodes) {

    public GeminiProperties {
        apiKey = apiKey == null ? "" : apiKey.trim();
        languageCodes = languageCodes == null
                ? List.of()
                : languageCodes.stream().map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    public boolean enabled() {
        return !apiKey.isEmpty();
    }
}

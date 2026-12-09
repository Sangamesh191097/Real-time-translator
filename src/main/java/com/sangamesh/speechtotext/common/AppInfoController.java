package com.sangamesh.speechtotext.common;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.sangamesh.speechtotext.live.GeminiProperties;

@RestController
@RequestMapping("/api")
public class AppInfoController {

    private final JdbcTemplate jdbc;
    private final GeminiProperties gemini;

    public AppInfoController(JdbcTemplate jdbc, GeminiProperties gemini) {
        this.jdbc = jdbc;
        this.gemini = gemini;
    }

    /** Tells the UI whether the server-side Gemini engine is available. */
    @GetMapping("/config")
    public Map<String, Object> config() {
        return Map.of("gemini_enabled", gemini.enabled(), "gemini_model", gemini.model());
    }

    /** Health check for the cloud platform. */
    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        try {
            jdbc.queryForObject("SELECT 1", Integer.class);
            return ResponseEntity.ok(Map.of("status", "ok", "db", "up"));
        } catch (RuntimeException e) {
            return ResponseEntity.status(503).body(Map.of("status", "degraded", "db", "down"));
        }
    }
}

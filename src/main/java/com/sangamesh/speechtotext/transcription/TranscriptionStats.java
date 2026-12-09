package com.sangamesh.speechtotext.transcription;

import java.util.Map;

/** Totals for the dashboard: how many transcriptions, how much audio, and per engine. */
public record TranscriptionStats(long total, long totalDurationMs, Map<String, Long> byEngine) {
}

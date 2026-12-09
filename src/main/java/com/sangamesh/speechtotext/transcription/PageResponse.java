package com.sangamesh.speechtotext.transcription;

import java.util.List;

public record PageResponse<T>(List<T> data, int page, int limit, long total) {
}

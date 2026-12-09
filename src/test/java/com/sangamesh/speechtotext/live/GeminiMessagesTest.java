package com.sangamesh.speechtotext.live;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Base64;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

class GeminiMessagesTest {

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void setupRequestsTextTranscriptionWithAutoLanguageDetection() throws Exception {
        JsonNode setup = json.readTree(GeminiMessages.setup("gemini-3.5-transcribe-live", List.of())).path("setup");

        assertThat(setup.path("model").asText()).isEqualTo("models/gemini-3.5-transcribe-live");
        assertThat(setup.path("generationConfig").path("responseModalities").get(0).asText()).isEqualTo("TEXT");
        assertThat(setup.path("inputAudioTranscription").path("languageCodes").isArray()).isTrue();
        assertThat(setup.path("inputAudioTranscription").path("languageCodes")).isEmpty();
    }

    @Test
    void setupPassesExplicitLanguageCodes() throws Exception {
        JsonNode codes = json.readTree(GeminiMessages.setup("m", List.of("hi-IN", "en-IN")))
                .path("setup").path("inputAudioTranscription").path("languageCodes");

        assertThat(codes.get(0).asText()).isEqualTo("hi-IN");
        assertThat(codes.get(1).asText()).isEqualTo("en-IN");
    }

    @Test
    void audioIsBase64Pcm16k() throws Exception {
        byte[] pcm = {1, 2, 3, 4};
        JsonNode audio = json.readTree(GeminiMessages.audio(pcm)).path("realtimeInput").path("audio");

        assertThat(audio.path("mimeType").asText()).isEqualTo("audio/pcm;rate=16000");
        assertThat(Base64.getDecoder().decode(audio.path("data").asText())).containsExactly(pcm);
    }

    @Test
    void audioStreamEndFlag() throws Exception {
        assertThat(json.readTree(GeminiMessages.audioStreamEnd()).path("realtimeInput").path("audioStreamEnd").asBoolean())
                .isTrue();
    }

    @Test
    void parsesSetupComplete() {
        assertThat(GeminiMessages.parse("{\"setupComplete\":{}}"))
                .containsExactly(new ServerEvent(ServerEvent.Type.READY, null));
    }

    @Test
    void parsesInterimAndFinalHinglishText() {
        String raw = "{\"serverContent\":{"
                + "\"interimInputTranscription\":{\"text\":\"kal meeting\"},"
                + "\"inputTranscription\":{\"text\":\"कल meeting है at 10 AM\"}}}";

        assertThat(GeminiMessages.parse(raw)).containsExactly(
                new ServerEvent(ServerEvent.Type.INTERIM, "kal meeting"),
                new ServerEvent(ServerEvent.Type.FINAL, "कल meeting है at 10 AM"));
    }

    @Test
    void goAwayAndErrorsBecomeErrorEvents() {
        assertThat(GeminiMessages.parse("{\"goAway\":{\"timeLeft\":\"5s\"}}"))
                .extracting(ServerEvent::type).containsExactly(ServerEvent.Type.ERROR);
        assertThat(GeminiMessages.parse("{\"error\":{\"message\":\"bad key\"}}"))
                .containsExactly(new ServerEvent(ServerEvent.Type.ERROR, "bad key"));
    }

    @Test
    void ignoresGarbageAndUnrelatedMessages() {
        assertThat(GeminiMessages.parse("not json")).isEmpty();
        assertThat(GeminiMessages.parse("[]")).isEmpty();
        assertThat(GeminiMessages.parse("{\"serverContent\":{\"turnComplete\":true}}")).isEmpty();
    }
}

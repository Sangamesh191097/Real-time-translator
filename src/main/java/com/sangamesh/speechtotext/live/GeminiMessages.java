package com.sangamesh.speechtotext.live;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Builds and parses the JSON messages of the Gemini Live API (BidiGenerateContent) for transcription.
 * Kept free of I/O so it can be unit-tested.
 */
public final class GeminiMessages {

    private static final ObjectMapper JSON = new ObjectMapper();

    private GeminiMessages() {
    }

    /** First message on the socket: model + "transcribe my input audio". */
    public static String setup(String model, List<String> languageCodes) {
        ObjectNode setup = JSON.createObjectNode();
        ObjectNode body = setup.putObject("setup");
        body.put("model", "models/" + model);
        body.putObject("generationConfig").putArray("responseModalities").add("TEXT");
        // An empty list means automatic language detection, which is what lets
        // a single utterance switch between Hindi and English.
        var codes = body.putObject("inputAudioTranscription").putArray("languageCodes");
        languageCodes.forEach(codes::add);
        return setup.toString();
    }

    /** One chunk of 16 kHz, 16-bit little-endian mono PCM. */
    public static String audio(byte[] pcm16k) {
        ObjectNode msg = JSON.createObjectNode();
        ObjectNode audio = msg.putObject("realtimeInput").putObject("audio");
        audio.put("data", Base64.getEncoder().encodeToString(pcm16k));
        audio.put("mimeType", "audio/pcm;rate=16000");
        return msg.toString();
    }

    /** Tells Gemini the speaker stopped, so it flushes the last final transcript. */
    public static String audioStreamEnd() {
        ObjectNode msg = JSON.createObjectNode();
        msg.putObject("realtimeInput").put("audioStreamEnd", true);
        return msg.toString();
    }

    /** Extracts the events the browser cares about from one Gemini server message. */
    public static List<ServerEvent> parse(String raw) {
        List<ServerEvent> events = new ArrayList<>();
        JsonNode msg;
        try {
            msg = JSON.readTree(raw);
        } catch (JsonProcessingException e) {
            return events;
        }
        if (msg == null || !msg.isObject()) {
            return events;
        }
        if (msg.has("setupComplete")) {
            events.add(new ServerEvent(ServerEvent.Type.READY, null));
        }
        JsonNode content = msg.path("serverContent");
        String interim = content.path("interimInputTranscription").path("text").asText("");
        if (!interim.isEmpty()) {
            events.add(new ServerEvent(ServerEvent.Type.INTERIM, interim));
        }
        String fin = content.path("inputTranscription").path("text").asText("");
        if (!fin.isEmpty()) {
            events.add(new ServerEvent(ServerEvent.Type.FINAL, fin));
        }
        if (msg.has("goAway")) {
            events.add(new ServerEvent(ServerEvent.Type.ERROR, "Session time limit reached, please start again"));
        }
        if (msg.has("error")) {
            events.add(new ServerEvent(ServerEvent.Type.ERROR, msg.path("error").path("message").asText("Gemini error")));
        }
        return events;
    }
}

package com.sangamesh.speechtotext.live;

import java.io.IOException;
import java.net.http.HttpClient;
import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Browser &lt;-&gt; server &lt;-&gt; Gemini Live proxy at {@code /ws/transcribe}.
 *
 * <ul>
 *   <li>Browser sends binary frames of 16 kHz 16-bit mono PCM, and the text frame {@code {"type":"stop"}}.</li>
 *   <li>Server sends {@code {"type":"ready|interim|final|error|closed","text":...}}.</li>
 * </ul>
 * The Gemini API key stays on the server.
 */
@Component
public class LiveTranscriptionHandler extends AbstractWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(LiveTranscriptionHandler.class);
    private static final String GEMINI = "gemini";
    private static final String OUT = "out";

    private final GeminiProperties props;
    private final HttpClient http;
    private final ObjectMapper json = new ObjectMapper();

    public LiveTranscriptionHandler(GeminiProperties props) {
        this.props = props;
        this.http = HttpClient.newHttpClient();
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws IOException {
        // Gemini replies on other threads, so writes to the browser go through a thread-safe decorator.
        WebSocketSession out = new ConcurrentWebSocketSessionDecorator(session, 5_000, 256 * 1024);
        session.getAttributes().put(OUT, out);

        if (!props.enabled()) {
            send(out, new ServerEvent(ServerEvent.Type.ERROR, "GEMINI_API_KEY is not configured on the server"));
            session.close(CloseStatus.SERVER_ERROR);
            return;
        }
        GeminiLiveSession gemini = GeminiLiveSession.open(http, props, event -> {
            send(out, event);
            if (event.type() == ServerEvent.Type.CLOSED) {
                closeQuietly(session);
            }
        });
        session.getAttributes().put(GEMINI, gemini);
    }

    @Override
    protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) {
        GeminiLiveSession gemini = gemini(session);
        if (gemini != null) {
            ByteBuffer payload = message.getPayload();
            byte[] pcm = new byte[payload.remaining()];
            payload.get(pcm);
            gemini.sendAudio(pcm);
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        try {
            JsonNode ctrl = json.readTree(message.getPayload());
            GeminiLiveSession gemini = gemini(session);
            if (gemini != null && "stop".equals(ctrl.path("type").asText())) {
                gemini.endAudio();
            }
        } catch (IOException ignored) {
            // malformed control frame: ignore
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        GeminiLiveSession gemini = gemini(session);
        if (gemini != null) {
            gemini.close();
        }
    }

    private static GeminiLiveSession gemini(WebSocketSession session) {
        return (GeminiLiveSession) session.getAttributes().get(GEMINI);
    }

    private void send(WebSocketSession out, ServerEvent event) {
        if (!out.isOpen()) {
            return;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", event.typeName());
        if (event.text() != null) {
            body.put("text", event.text());
        }
        try {
            out.sendMessage(new TextMessage(json.writeValueAsString(body)));
        } catch (IOException | IllegalStateException e) {
            log.debug("Could not send to browser: {}", e.getMessage());
        }
    }

    private static void closeQuietly(WebSocketSession session) {
        try {
            if (session.isOpen()) {
                session.close(CloseStatus.NORMAL);
            }
        } catch (IOException ignored) {
            // already gone
        }
    }
}

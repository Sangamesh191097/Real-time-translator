package com.sangamesh.speechtotext.live;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;

/**
 * One streaming session with the Gemini Live API, using the JDK's built-in WebSocket client.
 *
 * <p>Thread-safety: audio arrives on servlet threads while Gemini replies on HttpClient threads.
 * The JDK WebSocket allows only one outstanding send, so sends are chained one after another.
 */
public final class GeminiLiveSession implements WebSocket.Listener {

    /** About 5 s of 100 ms chunks kept while waiting for Gemini to accept the setup. */
    static final int MAX_PENDING_CHUNKS = 50;

    private final Consumer<ServerEvent> events;
    private final String setupMessage;
    private final StringBuilder incoming = new StringBuilder();
    private final ByteArrayOutputStream incomingBinary = new ByteArrayOutputStream();
    private final Deque<byte[]> pending = new ArrayDeque<>();

    private WebSocket socket;
    private boolean ready;
    private boolean closed;
    private CompletableFuture<?> sendChain = CompletableFuture.completedFuture(null);

    private GeminiLiveSession(String setupMessage, Consumer<ServerEvent> events) {
        this.setupMessage = setupMessage;
        this.events = events;
    }

    public static GeminiLiveSession open(HttpClient http, GeminiProperties props, Consumer<ServerEvent> events) {
        GeminiLiveSession session = new GeminiLiveSession(
                GeminiMessages.setup(props.model(), props.languageCodes()), events);
        URI uri = URI.create(props.wsUrl() + "?key=" + URLEncoder.encode(props.apiKey(), StandardCharsets.UTF_8));
        http.newWebSocketBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .buildAsync(uri, session)
                .exceptionally(err -> {
                    session.fail("Could not connect to Gemini: " + rootMessage(err));
                    return null;
                });
        return session;
    }

    /** Queues one PCM chunk; buffered until Gemini has acknowledged the setup. */
    public synchronized void sendAudio(byte[] pcm) {
        if (closed) {
            return;
        }
        if (!ready) {
            if (pending.size() < MAX_PENDING_CHUNKS) {
                pending.add(pcm);
            }
            return;
        }
        enqueue(GeminiMessages.audio(pcm));
    }

    /** The user pressed stop: ask Gemini to flush the final transcript. */
    public synchronized void endAudio() {
        if (!closed && ready) {
            enqueue(GeminiMessages.audioStreamEnd());
        }
    }

    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        pending.clear();
        if (socket != null) {
            socket.abort();
        }
    }

    // --- WebSocket.Listener (called on HttpClient threads) ---

    @Override
    public void onOpen(WebSocket webSocket) {
        synchronized (this) {
            socket = webSocket;
            if (closed) {
                webSocket.abort();
                return;
            }
            enqueue(setupMessage);
        }
        webSocket.request(1);
    }

    @Override
    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
        incoming.append(data);
        if (last) {
            String message = incoming.toString();
            incoming.setLength(0);
            handleMessage(message);
        }
        webSocket.request(1);
        return null;
    }

    /** Gemini Live sends its JSON messages as binary (UTF-8) frames, so both frame types are handled. */
    @Override
    public CompletionStage<?> onBinary(WebSocket webSocket, ByteBuffer data, boolean last) {
        byte[] chunk = new byte[data.remaining()];
        data.get(chunk);
        incomingBinary.write(chunk, 0, chunk.length);
        if (last) {
            String message = incomingBinary.toString(StandardCharsets.UTF_8);
            incomingBinary.reset();
            handleMessage(message);
        }
        webSocket.request(1);
        return null;
    }

    private void handleMessage(String message) {
        for (ServerEvent event : GeminiMessages.parse(message)) {
            if (event.type() == ServerEvent.Type.READY) {
                markReady();
            }
            events.accept(event);
        }
    }

    @Override
    public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
        synchronized (this) {
            closed = true;
        }
        events.accept(new ServerEvent(ServerEvent.Type.CLOSED, statusCode + (reason.isEmpty() ? "" : " " + reason)));
        return null;
    }

    @Override
    public void onError(WebSocket webSocket, Throwable error) {
        fail("Gemini connection error: " + rootMessage(error));
    }

    // --- internals ---

    private synchronized void markReady() {
        ready = true;
        while (!pending.isEmpty()) {
            enqueue(GeminiMessages.audio(pending.poll()));
        }
    }

    /** Caller must hold the lock. */
    private void enqueue(String json) {
        WebSocket ws = socket;
        sendChain = sendChain
                .handle((ok, err) -> null) // a failed send must not block the ones after it
                .thenCompose(ignored -> ws.sendText(json, true));
    }

    private void fail(String message) {
        boolean wasClosed;
        synchronized (this) {
            wasClosed = closed;
            closed = true;
        }
        if (!wasClosed) {
            events.accept(new ServerEvent(ServerEvent.Type.ERROR, message));
            events.accept(new ServerEvent(ServerEvent.Type.CLOSED, null));
        }
    }

    private static String rootMessage(Throwable t) {
        Throwable root = t;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        return root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage();
    }
}

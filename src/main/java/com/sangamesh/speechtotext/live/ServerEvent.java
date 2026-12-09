package com.sangamesh.speechtotext.live;

/** An event relayed from Gemini to the browser. */
public record ServerEvent(Type type, String text) {

    public enum Type {
        /** Gemini accepted the session setup; audio can flow. */
        READY,
        /** Low-latency partial text, replaced as the speaker continues (live captions). */
        INTERIM,
        /** Finalised text for a segment, emitted on a pause or turn end. */
        FINAL,
        ERROR,
        CLOSED
    }

    public String typeName() {
        return type.name().toLowerCase();
    }
}

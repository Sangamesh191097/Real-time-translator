-- Transcriptions saved from live sessions (or added/edited by hand in the dashboard).
CREATE TABLE IF NOT EXISTS transcriptions (
  id           SERIAL PRIMARY KEY,
  title        VARCHAR(200) NOT NULL,
  content      TEXT         NOT NULL,
  language     VARCHAR(40)  NOT NULL DEFAULT 'auto',  -- e.g. auto, hi-IN, en-IN, hi-en (code-mixed)
  engine       VARCHAR(40)  NOT NULL DEFAULT 'gemini-live', -- gemini-live | web-speech | manual
  duration_ms  INTEGER      NOT NULL DEFAULT 0 CHECK (duration_ms >= 0),
  created_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
  updated_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_transcriptions_created_at ON transcriptions (created_at DESC);

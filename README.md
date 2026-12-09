# Speech to Text: real-time Hindi + English transcription

A Spring Boot web app. You speak, possibly mixing Hindi and English in one sentence, and the words appear live as you talk. Saved transcriptions go into PostgreSQL. A dashboard lists them with search, pagination and full CRUD, and any of them can be read back aloud.

> Example: *"Kal meeting hai at 10 AM, please sabko inform kar dena."*

**Live demo:** `<add your Render URL here>`

## Features

| | |
|---|---|
| **Real-time speech-to-text** | Uses the Gemini Live API (`gemini-3.5-transcribe-live`). Interim text appears while you speak, and the final text arrives after each pause. |
| **Multilingual / code-mixed** | Automatic language detection (`languageCodes: []`), so one sentence can switch between Hindi and English. |
| **Fallback engine** | The browser's own speech recognition (`hi-IN` / `en-IN`), so the app still works without an API key. |
| **History dashboard** | Create, read, update and delete, plus search (title and text) and pagination. |
| **Text-to-speech** | 🔊 reads any transcript aloud with the browser's built-in speech synthesis. It needs no API key and picks a Hindi voice for Devanagari text. |
| **Secure by design** | The API key stays on the server (the browser talks to our WebSocket proxy, never to Google directly). The WebSocket is same-origin only, and all SQL is parameterised. |

## Architecture

```
Browser                                  Spring Boot (Java 21)                    Google
───────                                  ─────────────────────                    ──────
mic ─► AudioWorklet (48k → 16 kHz PCM)
        │  binary frames (100 ms)        /ws/transcribe
        └──────────────────────────────► LiveTranscriptionHandler ──► GeminiLiveSession ─► Gemini Live API
                                                  ▲       (JDK java.net.http WebSocket)      │
  live captions ◄── {interim|final} JSON ─────────┘◄──────────────────────────────────────────┘

dashboard ──── REST /api/transcriptions ──► Controller ─► Service ─► Repository (JdbcTemplate) ─► PostgreSQL
```

```
src/main/java/com/sangamesh/speechtotext/
├── transcription/   REST CRUD: controller, service, repository, DTOs (Bean Validation)
├── live/            WebSocket proxy to Gemini Live: handler, session, message builder/parser
└── common/          JSON error handling, /api/config, /api/health
src/main/resources/
├── schema.sql       table definition (applied on startup)
└── static/          front end: plain HTML/CSS/JS, AudioWorklet PCM encoder
```

## REST API

| Method | Path | Description |
|---|---|---|
| `GET` | `/api/transcriptions?q=&page=1&limit=10` | List (newest first), with search and pagination |
| `GET` | `/api/transcriptions/{id}` | Get one |
| `POST` | `/api/transcriptions` | Create `{title, content, language?, engine?, duration_ms?}` |
| `PUT` | `/api/transcriptions/{id}` | Partial update (any of the fields above) |
| `DELETE` | `/api/transcriptions/{id}` | Delete |
| `GET` | `/api/health` | Health and DB check |

Errors come back as `{"error": "...", "details": [...]}` with the right status code (400, 404 or 500).

## Run locally

**Option A: Docker (easiest)**
```bash
export GEMINI_API_KEY=your_key      # free key: https://aistudio.google.com/apikey (optional)
docker compose up --build
# open http://localhost:8080
```

**Option B: Maven + a local PostgreSQL**
```bash
createdb speech_to_text             # defaults: localhost:5432, user/password postgres/postgres
export GEMINI_API_KEY=your_key
mvn spring-boot:run
```

| Env var | Default | |
|---|---|---|
| `GEMINI_API_KEY` | *(empty)* | Without it, the UI uses the browser engine |
| `GEMINI_MODEL` | `gemini-3.5-transcribe-live` | |
| `GEMINI_LANGUAGE_CODES` | *(empty = auto-detect)* | e.g. `hi-IN,en-IN` |
| `DB_HOST` / `DB_PORT` / `DB_NAME` / `DB_USER` / `DB_PASSWORD` | `localhost` / `5432` / `speech_to_text` / `postgres` / `postgres` | |
| `DB_PARAMS` | *(empty)* | Extra JDBC params, e.g. `?sslmode=require` for Neon/Supabase |
| `PORT` | `8080` | |

## Tests

```bash
docker compose up -d db   # or any local PostgreSQL with a speech_to_text database
mvn verify
```
- `GeminiMessagesTest`: building the setup and audio messages, and parsing interim, final, error and garbage replies (including Hinglish text).
- `TranscriptionApiTest`: the full CRUD flow, search and pagination, and validation errors, all against a real PostgreSQL.

GitHub Actions runs these on every push (`.github/workflows/ci.yml`).

## Deploy (Render, free tier)

1. Push this repo to GitHub.
2. On [Render](https://render.com), choose **New → Blueprint** and select the repo. `render.yaml` creates the web service (Docker) and a PostgreSQL database, and wires them together.
3. Paste your `GEMINI_API_KEY` when Render asks for it.
4. Open the `https://…onrender.com` URL. The microphone needs HTTPS, which Render provides.

> Free Render instances sleep when idle, so the first request can take about a minute.

## Notes and possible next steps

- Gemini Live sessions are limited to about 10 minutes. The UI shows a message when Google ends a session.
- A fully self-hosted open-source engine (Whisper or Vosk behind the same `/ws/transcribe` contract) could replace Gemini without touching the front end.
- Possible additions: user accounts, storing the audio file next to each transcript, and an open-source TTS model (for example, Piper) on the server for consistent voices.

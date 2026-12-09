package com.sangamesh.speechtotext.transcription;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * End-to-end CRUD tests against a real PostgreSQL, configured through the DB_* env vars
 * (a service container in CI; `docker compose up db` locally).
 */
@SpringBootTest(properties = "gemini.api-key=")
@AutoConfigureMockMvc
class TranscriptionApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    private final ObjectMapper json = new ObjectMapper();

    @BeforeEach
    void clean() {
        jdbc.execute("TRUNCATE transcriptions RESTART IDENTITY");
    }

    private long create(String title, String content) throws Exception {
        String body = mvc.perform(post("/api/transcriptions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"" + title + "\",\"content\":\"" + content
                                + "\",\"engine\":\"gemini-live\",\"duration_ms\":4200}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode node = json.readTree(body);
        return node.path("id").asLong();
    }

    @Test
    void createReadUpdateDelete() throws Exception {
        long id = create("Standup", "कल meeting है at 10 AM, please sabko inform kar dena");

        mvc.perform(get("/api/transcriptions/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title", is("Standup")))
                .andExpect(jsonPath("$.content", containsString("कल meeting")))
                .andExpect(jsonPath("$.engine", is("gemini-live")))
                .andExpect(jsonPath("$.duration_ms", is(4200)))
                .andExpect(jsonPath("$.language", is("auto")));

        mvc.perform(put("/api/transcriptions/" + id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Daily standup\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title", is("Daily standup")))
                .andExpect(jsonPath("$.content", containsString("sabko inform")));

        mvc.perform(delete("/api/transcriptions/" + id)).andExpect(status().isNoContent());
        mvc.perform(get("/api/transcriptions/" + id)).andExpect(status().isNotFound());
        mvc.perform(delete("/api/transcriptions/" + id)).andExpect(status().isNotFound());
    }

    @Test
    void listSearchesAndPaginatesNewestFirst() throws Exception {
        create("One", "hello world");
        create("Two", "namaste duniya");
        create("Three", "hello again");

        mvc.perform(get("/api/transcriptions").param("limit", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total", is(3)))
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0].title", is("Three")));

        mvc.perform(get("/api/transcriptions").param("q", "HELLO"))
                .andExpect(jsonPath("$.total", is(2)));

        mvc.perform(get("/api/transcriptions").param("q", "100%"))
                .andExpect(jsonPath("$.total", is(0)));
    }

    @Test
    void rejectsInvalidInput() throws Exception {
        mvc.perform(post("/api/transcriptions").contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error", is("Validation failed")));

        mvc.perform(post("/api/transcriptions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"t\",\"content\":\"c\",\"engine\":\"whisper\"}"))
                .andExpect(status().isBadRequest());

        long id = create("t", "c");
        mvc.perform(put("/api/transcriptions/" + id).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/api/transcriptions/" + id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"   \"}"))
                .andExpect(status().isBadRequest());

        mvc.perform(get("/api/transcriptions/abc")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/transcriptions/0")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/transcriptions").contentType(MediaType.APPLICATION_JSON).content("{oops"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void statsSumsCountsAndDurationPerEngine() throws Exception {
        mvc.perform(get("/api/transcriptions/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total", is(0)))
                .andExpect(jsonPath("$.total_duration_ms", is(0)));

        create("a", "one");   // gemini-live, 4200 ms each
        create("b", "two");
        mvc.perform(post("/api/transcriptions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"c\",\"content\":\"three\"}"))  // manual, 0 ms
                .andExpect(status().isCreated());

        mvc.perform(get("/api/transcriptions/stats"))
                .andExpect(jsonPath("$.total", is(3)))
                .andExpect(jsonPath("$.total_duration_ms", is(8400)))
                .andExpect(jsonPath("$.by_engine['gemini-live']", is(2)))
                .andExpect(jsonPath("$.by_engine['manual']", is(1)));
    }

    @Test
    void configReportsGeminiDisabledWithoutKey() throws Exception {
        mvc.perform(get("/api/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gemini_enabled", is(false)));
        mvc.perform(get("/api/health")).andExpect(jsonPath("$.db", is("up")));
    }
}

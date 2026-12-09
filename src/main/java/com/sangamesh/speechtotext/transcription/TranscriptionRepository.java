package com.sangamesh.speechtotext.transcription;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Plain JDBC access to the {@code transcriptions} table. All SQL is parameterised. */
@Repository
public class TranscriptionRepository {

    private static final String COLUMNS =
            "id, title, content, language, engine, duration_ms, created_at, updated_at";

    private final JdbcTemplate jdbc;

    public TranscriptionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Transcription> findPage(String search, int limit, int offset) {
        if (search == null || search.isBlank()) {
            return jdbc.query("SELECT " + COLUMNS + " FROM transcriptions ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?",
                    this::map, limit, offset);
        }
        String like = "%" + escapeLike(search.trim()) + "%";
        return jdbc.query("SELECT " + COLUMNS + " FROM transcriptions WHERE title ILIKE ? OR content ILIKE ?"
                        + " ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?",
                this::map, like, like, limit, offset);
    }

    public long count(String search) {
        Long n;
        if (search == null || search.isBlank()) {
            n = jdbc.queryForObject("SELECT COUNT(*) FROM transcriptions", Long.class);
        } else {
            String like = "%" + escapeLike(search.trim()) + "%";
            n = jdbc.queryForObject("SELECT COUNT(*) FROM transcriptions WHERE title ILIKE ? OR content ILIKE ?",
                    Long.class, like, like);
        }
        return n == null ? 0 : n;
    }

    public Optional<Transcription> findById(long id) {
        return jdbc.query("SELECT " + COLUMNS + " FROM transcriptions WHERE id = ?", this::map, id)
                .stream().findFirst();
    }

    public Transcription insert(String title, String content, String language, String engine, int durationMs) {
        return jdbc.queryForObject("INSERT INTO transcriptions (title, content, language, engine, duration_ms)"
                        + " VALUES (?, ?, ?, ?, ?) RETURNING " + COLUMNS,
                this::map, title, content, language, engine, durationMs);
    }

    /**
     * Updates only the given columns. Keys come from {@link TranscriptionService}'s fixed whitelist,
     * never from the client, so building the SET clause from them is safe.
     */
    public Optional<Transcription> update(long id, LinkedHashMap<String, Object> changes) {
        List<String> sets = new ArrayList<>();
        List<Object> args = new ArrayList<>();
        for (Map.Entry<String, Object> e : changes.entrySet()) {
            sets.add(e.getKey() + " = ?");
            args.add(e.getValue());
        }
        args.add(id);
        String sql = "UPDATE transcriptions SET " + String.join(", ", sets) + ", updated_at = NOW()"
                + " WHERE id = ? RETURNING " + COLUMNS;
        return jdbc.query(sql, this::map, args.toArray()).stream().findFirst();
    }

    public TranscriptionStats stats() {
        Map<String, Long> byEngine = new LinkedHashMap<>();
        long[] totals = new long[2];
        jdbc.query("SELECT engine, COUNT(*) AS n, COALESCE(SUM(duration_ms), 0) AS ms"
                        + " FROM transcriptions GROUP BY engine ORDER BY n DESC, engine",
                (ResultSet rs) -> {
                    long n = rs.getLong("n");
                    byEngine.put(rs.getString("engine"), n);
                    totals[0] += n;
                    totals[1] += rs.getLong("ms");
                });
        return new TranscriptionStats(totals[0], totals[1], byEngine);
    }

    public boolean delete(long id) {
        return jdbc.update("DELETE FROM transcriptions WHERE id = ?", id) > 0;
    }

    private Transcription map(ResultSet rs, int rowNum) throws SQLException {
        return new Transcription(
                rs.getLong("id"),
                rs.getString("title"),
                rs.getString("content"),
                rs.getString("language"),
                rs.getString("engine"),
                rs.getInt("duration_ms"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("updated_at", OffsetDateTime.class));
    }

    /** So a search for "50%" matches the literal text instead of acting as a wildcard. */
    private static String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}

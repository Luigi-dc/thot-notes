package app.thot.core.search;

import app.thot.core.markdown.NoteScanner;
import app.thot.core.vault.NoteMeta;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * SQLite FTS5 cache. The database contains only derived data and can be deleted at any
 * time; Thot rebuilds it from Markdown. If the JDBC/native driver is unavailable
 * (notably in a GraalVM mobile image), SearchService transparently falls back.
 */
public final class SqliteSearchIndex implements SearchIndex {

    private final Connection connection;
    private final Path file;

    public SqliteSearchIndex(Path file) throws Exception {
        this.file = file;
        Files.createDirectories(file.getParent());
        Class.forName("org.sqlite.JDBC");
        connection = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA journal_mode=WAL");
            statement.execute("PRAGMA synchronous=NORMAL");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS notes(
                        path TEXT PRIMARY KEY,
                        title TEXT NOT NULL,
                        content TEXT NOT NULL,
                        tags TEXT NOT NULL,
                        modified INTEGER NOT NULL
                    )""");
            statement.execute("""
                    CREATE VIRTUAL TABLE IF NOT EXISTS notes_fts USING fts5(
                        path UNINDEXED, title, content, tags, tokenize='unicode61 remove_diacritics 2'
                    )""");
        }
    }

    @Override
    public synchronized void rebuild(Collection<NoteMeta> notes) throws Exception {
        connection.setAutoCommit(false);
        try (Statement clear = connection.createStatement()) {
            clear.executeUpdate("DELETE FROM notes_fts");
            clear.executeUpdate("DELETE FROM notes");
            try (PreparedStatement ps = connection.prepareStatement(
                    "INSERT INTO notes(path,title,content,tags,modified) VALUES(?,?,?,?,?)")) {
                for (NoteMeta note : notes) {
                    bind(ps, note);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            try (PreparedStatement ps = connection.prepareStatement(
                    "INSERT INTO notes_fts(path,title,content,tags) VALUES(?,?,?,?)")) {
                for (NoteMeta note : notes) {
                    ps.setString(1, note.key());
                    ps.setString(2, note.title());
                    ps.setString(3, note.body());
                    ps.setString(4, tags(note));
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            connection.commit();
        } catch (Exception ex) {
            connection.rollback();
            throw ex;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    @Override
    public synchronized void upsert(NoteMeta note) throws SQLException {
        connection.setAutoCommit(false);
        try {
            delete(note.key());
            try (PreparedStatement ps = connection.prepareStatement(
                    "INSERT INTO notes(path,title,content,tags,modified) VALUES(?,?,?,?,?)")) {
                bind(ps, note);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = connection.prepareStatement(
                    "INSERT INTO notes_fts(path,title,content,tags) VALUES(?,?,?,?)")) {
                ps.setString(1, note.key());
                ps.setString(2, note.title());
                ps.setString(3, note.body());
                ps.setString(4, tags(note));
                ps.executeUpdate();
            }
            connection.commit();
        } catch (SQLException ex) {
            connection.rollback();
            throw ex;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    @Override
    public synchronized void remove(String noteKey) throws SQLException {
        delete(noteKey);
    }

    private void delete(String path) throws SQLException {
        try (PreparedStatement a = connection.prepareStatement("DELETE FROM notes_fts WHERE path=?")) {
            a.setString(1, path);
            a.executeUpdate();
        }
        try (PreparedStatement b = connection.prepareStatement("DELETE FROM notes WHERE path=?")) {
            b.setString(1, path);
            b.executeUpdate();
        }
    }

    @Override
    public synchronized List<Hit> search(String query, int limit) throws SQLException {
        if (query == null || query.isBlank()) return List.of();
        SearchEngine.SearchQuery parsed = SearchEngine.parseQuery(query);
        List<String> positive = new ArrayList<>();
        positive.addAll(parsed.phrases());
        positive.addAll(parsed.positiveTerms());
        String first = positive.isEmpty() ? null : positive.get(0);

        StringBuilder sql = new StringBuilder();
        List<Object> params = new ArrayList<>();
        if (!positive.isEmpty()) {
            sql.append("SELECT n.path,n.title,n.content,n.modified,bm25(notes_fts) AS rank ")
                    .append("FROM notes_fts JOIN notes n ON n.path=notes_fts.path WHERE notes_fts MATCH ?");
            params.add(ftsExpression(positive));
        } else {
            sql.append("SELECT n.path,n.title,n.content,n.modified,0.0 AS rank FROM notes n WHERE 1=1");
        }
        for (String tag : parsed.tags()) {
            sql.append(" AND lower(n.tags) LIKE ?");
            params.add("%|" + NoteScanner.tagKey(tag) + "|%");
        }
        for (String path : parsed.paths()) {
            sql.append(" AND lower(n.path) LIKE ?");
            params.add("%" + path.toLowerCase(Locale.ROOT) + "%");
        }
        for (String file : parsed.files()) {
            sql.append(" AND (lower(n.title) LIKE ? OR lower(n.path) LIKE ?)");
            params.add("%" + file.toLowerCase(Locale.ROOT) + "%");
            params.add("%" + file.toLowerCase(Locale.ROOT) + "%");
        }
        for (String negative : parsed.negativeTerms()) {
            sql.append(" AND lower(n.title || ' ' || n.content || ' ' || n.path) NOT LIKE ?");
            params.add("%" + negative.toLowerCase(Locale.ROOT) + "%");
        }
        sql.append(" ORDER BY rank LIMIT ?");
        params.add(Math.max(1, Math.min(200, limit)));

        List<Hit> hits = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) ps.setObject(i + 1, params.get(i));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String path = rs.getString("path");
                    String title = rs.getString("title");
                    String content = rs.getString("content");
                    long modified = rs.getLong("modified");
                    double rank = rs.getDouble("rank");
                    hits.add(new Hit(Path.of(path), title, snippet(content, first), Instant.ofEpochMilli(modified),
                            positive.isEmpty() ? 1.0 : Math.max(0.5, -rank)));
                }
            }
        }
        return hits;
    }

    @Override
    public synchronized int size() {
        try (Statement s = connection.createStatement();
             ResultSet rs = s.executeQuery("SELECT count(*) FROM notes")) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (SQLException ex) {
            return 0;
        }
    }

    @Override public String backendName() { return "SQLite FTS5"; }

    @Override
    public synchronized void close() throws SQLException {
        if (!connection.isClosed()) connection.close();
    }

    public Path file() { return file; }

    private static void bind(PreparedStatement ps, NoteMeta note) throws SQLException {
        ps.setString(1, note.key());
        ps.setString(2, note.title());
        ps.setString(3, note.body());
        ps.setString(4, tags(note));
        ps.setLong(5, note.modified().toEpochMilli());
    }

    private static String tags(NoteMeta note) {
        StringBuilder sb = new StringBuilder("|");
        for (String tag : note.tags()) sb.append(NoteScanner.tagKey(tag)).append('|');
        return sb.toString();
    }

    private static String ftsExpression(List<String> terms) {
        StringBuilder sb = new StringBuilder();
        for (String term : terms) {
            if (sb.length() > 0) sb.append(" AND ");
            sb.append('"').append(term.replace("\"", "\"\"")).append('"');
        }
        return sb.toString();
    }

    private static String snippet(String content, String needle) {
        String text = content == null ? "" : content.replaceAll("\\s+", " ").strip();
        if (text.isEmpty()) return "";
        if (needle != null && !needle.isBlank()) {
            int index = text.toLowerCase(Locale.ROOT).indexOf(needle.toLowerCase(Locale.ROOT));
            if (index >= 0) {
                int start = Math.max(0, index - 70);
                int end = Math.min(text.length(), index + needle.length() + 120);
                return (start > 0 ? "…" : "") + text.substring(start, end).strip() + (end < text.length() ? "…" : "");
            }
        }
        return text.length() > 190 ? text.substring(0, 190).strip() + "…" : text;
    }
}

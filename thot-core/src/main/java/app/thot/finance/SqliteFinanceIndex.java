package app.thot.finance;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * SQLite-backed index at {@code .thot/finance.db}. It is a pure cache: losing it
 * is harmless because it is rebuilt from the month CSVs.
 */
public final class SqliteFinanceIndex implements FinanceIndex {

    private static final String INSERT_SQL = "INSERT OR REPLACE INTO transactions (" +
            "id,type,date,amountCents,account,category,subcategory,description,notes,tags," +
            "attachment,noteLink,transferAccount,parentId,createdAt) VALUES " +
            "(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";

    private final Path file;

    public SqliteFinanceIndex(Path file) throws SQLException {
        this.file = file;
        if (file.getParent() != null) {
            try { Files.createDirectories(file.getParent()); } catch (java.io.IOException ignored) {}
        }
        createSchema();
    }

    private Connection open() throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + file);
    }

    private void createSchema() throws SQLException {
        try (Connection c = open(); Statement s = c.createStatement()) {
            s.execute("PRAGMA journal_mode=WAL");
            s.execute("CREATE TABLE IF NOT EXISTS transactions (" +
                    "id TEXT PRIMARY KEY, type TEXT NOT NULL, date TEXT NOT NULL, amountCents INTEGER NOT NULL, " +
                    "account TEXT NOT NULL, category TEXT NOT NULL, subcategory TEXT NOT NULL, " +
                    "description TEXT NOT NULL, notes TEXT NOT NULL, tags TEXT NOT NULL, " +
                    "attachment TEXT NOT NULL, noteLink TEXT NOT NULL, transferAccount TEXT NOT NULL, " +
                    "parentId TEXT NOT NULL, createdAt TEXT NOT NULL)");
            s.execute("CREATE INDEX IF NOT EXISTS idx_tx_date ON transactions(date)");
        }
    }

    @Override
    public void rebuild(List<Transaction> transactions) {
        try (Connection c = open()) {
            c.setAutoCommit(false);
            try (Statement s = c.createStatement()) {
                s.execute("DELETE FROM transactions");
            }
            try {
                upsertBatch(c, transactions);
                c.commit();
            } catch (SQLException ex) {
                try { c.rollback(); } catch (SQLException ignored) {}
                throw ex;
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("rebuild failed", ex);
        }
    }

    @Override
    public void upsert(Transaction t) {
        try (Connection c = open(); PreparedStatement p = c.prepareStatement(INSERT_SQL)) {
            bind(p, t);
            p.executeUpdate();
        } catch (SQLException ex) {
            throw new IllegalStateException("upsert failed", ex);
        }
    }

    @Override
    public void upsertAll(List<Transaction> transactions) {
        if (transactions == null || transactions.isEmpty()) return;
        try (Connection c = open()) {
            c.setAutoCommit(false);
            try {
                upsertBatch(c, transactions);
                c.commit();
            } catch (SQLException ex) {
                try { c.rollback(); } catch (SQLException ignored) {}
                throw ex;
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("upsertAll failed", ex);
        }
    }

    private static void upsertBatch(Connection c, List<Transaction> transactions) throws SQLException {
        if (transactions == null || transactions.isEmpty()) return;
        try (PreparedStatement p = c.prepareStatement(INSERT_SQL)) {
            int batch = 0;
            for (Transaction t : transactions) {
                bind(p, t);
                p.addBatch();
                if (++batch % 1000 == 0) {
                    p.executeBatch();
                    p.clearBatch();
                }
            }
            if (batch % 1000 != 0) p.executeBatch();
        }
    }

    @Override
    public void remove(String id) {
        try (Connection c = open(); PreparedStatement p = c.prepareStatement("DELETE FROM transactions WHERE id = ?")) {
            p.setString(1, id);
            p.executeUpdate();
        } catch (SQLException ex) {
            throw new IllegalStateException("remove failed", ex);
        }
    }

    @Override
    public List<Transaction> byMonth(YearMonth month) {
        String prefix = month.toString() + "-"; // "YYYY-MM-"
        String sql = "SELECT * FROM transactions WHERE date LIKE ? ORDER BY date, createdAt";
        try (Connection c = open(); PreparedStatement p = c.prepareStatement(sql)) {
            p.setString(1, prefix + "%");
            List<Transaction> result = new ArrayList<>();
            try (ResultSet rs = p.executeQuery()) {
                while (rs.next()) result.add(map(rs));
            }
            return result;
        } catch (SQLException ex) {
            throw new IllegalStateException("byMonth failed", ex);
        }
    }

    @Override
    public long income(YearMonth month) {
        return sum(month, "income");
    }

    @Override
    public long expense(YearMonth month) {
        return sum(month, "expense");
    }

    private long sum(YearMonth month, String type) {
        String sql = "SELECT COALESCE(SUM(amountCents),0) FROM transactions " +
                "WHERE date LIKE ? AND type = ? AND parentId = ''";
        try (Connection c = open(); PreparedStatement p = c.prepareStatement(sql)) {
            p.setString(1, month.toString() + "-%");
            p.setString(2, type);
            try (ResultSet rs = p.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("sum failed", ex);
        }
    }

    @Override
    public Map<String, Long> expenseByCategory(YearMonth month) {
        String sql = "SELECT category, COALESCE(SUM(amountCents),0) FROM transactions " +
                "WHERE date LIKE ? AND type = 'expense' AND parentId = '' GROUP BY category ORDER BY 2 DESC";
        try (Connection c = open(); PreparedStatement p = c.prepareStatement(sql)) {
            p.setString(1, month.toString() + "-%");
            Map<String, Long> result = new LinkedHashMap<>();
            try (ResultSet rs = p.executeQuery()) {
                while (rs.next()) result.put(rs.getString(1), rs.getLong(2));
            }
            return result;
        } catch (SQLException ex) {
            throw new IllegalStateException("expenseByCategory failed", ex);
        }
    }

    @Override
    public int size() {
        try (Connection c = open(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM transactions")) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (SQLException ex) {
            throw new IllegalStateException("size failed", ex);
        }
    }

    private static void bind(PreparedStatement p, Transaction t) throws SQLException {
        p.setString(1, t.id());
        p.setString(2, t.type().code());
        p.setString(3, t.date().toString());
        p.setLong(4, t.amountCents());
        p.setString(5, t.account());
        p.setString(6, t.category());
        p.setString(7, t.subcategory());
        p.setString(8, t.description());
        p.setString(9, t.notes());
        p.setString(10, String.join(",", t.tags()));
        p.setString(11, t.attachment());
        p.setString(12, t.noteLink());
        p.setString(13, t.transferAccount());
        p.setString(14, t.parentId());
        p.setString(15, t.createdAt() == null ? "" : t.createdAt().toString());
    }

    private static Transaction map(ResultSet rs) throws SQLException {
        List<String> tags = new ArrayList<>();
        String tagStr = rs.getString("tags");
        if (tagStr != null && !tagStr.isBlank()) {
            for (String tag : tagStr.split(",")) if (!tag.isBlank()) tags.add(tag);
        }
        Instant createdAt = Instant.EPOCH;
        String created = rs.getString("createdAt");
        if (created != null && !created.isBlank()) {
            try { createdAt = Instant.parse(created); } catch (RuntimeException ignored) {}
        }
        return new Transaction(
                rs.getString("id"),
                TransactionType.fromCode(rs.getString("type")),
                LocalDate.parse(rs.getString("date")),
                rs.getLong("amountCents"),
                rs.getString("account"),
                rs.getString("category"),
                rs.getString("subcategory"),
                rs.getString("description"),
                rs.getString("notes"),
                tags,
                rs.getString("attachment"),
                rs.getString("noteLink"),
                rs.getString("transferAccount"),
                rs.getString("parentId"),
                createdAt);
    }
}

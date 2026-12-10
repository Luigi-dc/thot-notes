package app.thot.finance;

import java.io.IOException;
import app.thot.core.storage.NioVaultStorage;
import app.thot.core.storage.StorageWrites;
import app.thot.core.storage.VaultStorage;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/**
 * Finance facade. The CSVs under {@code Finanze/} are the single source of truth;
 * this service performs atomic file writes, keeps a rebuildable index (SQLite with
 * in-memory fallback) and an id mirror, and notifies listeners after every change.
 */
public final class FinanceService implements AutoCloseable {

    private final VaultStorage storage;
    private final FinanceConfigStore configStore = new FinanceConfigStore();
    private final FinanceCsv csv = new FinanceCsv();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    private FinanceConfig config = new FinanceConfig();
    private FinanceIndex index;
    private boolean sqlite;
    private String fallbackReason = "";
    private final Map<String, Transaction> mirror = new LinkedHashMap<>();

    /**
     * A service over an index the caller chose; nothing here touches SQLite. The web
     * build (thot-core compiled to JavaScript, which has no JDBC) uses this with a
     * {@link MemoryFinanceIndex}.
     */
    public FinanceService(Path vaultRoot, FinanceIndex index) {
        this(new NioVaultStorage(vaultRoot), index);
    }

    public FinanceService(VaultStorage storage, FinanceIndex index) {
        this.storage = storage;
        this.index = index;
        this.sqlite = false;
        this.fallbackReason = "";
    }

    public FinanceService(Path vaultRoot) {
        this(new NioVaultStorage(vaultRoot));
    }

    public FinanceService(VaultStorage storage) {
        this.storage = storage;
        Path indexFile = storage.privateDir().resolve("finance.db");
        if (Boolean.getBoolean("thot.mobile")) {
            // sqlite-jdbc has no Android native library.  Opening it extracts a
            // .so and logs an UnsatisfiedLinkError before the fallback starts;
            // select the complete in-memory index up front instead.
            index = new MemoryFinanceIndex();
            sqlite = false;
            fallbackReason = "mobile: in-memory index";
            return;
        }
        try {
            index = new SqliteFinanceIndex(indexFile);
            sqlite = true;
        } catch (Exception | LinkageError ex) {
            index = new MemoryFinanceIndex();
            sqlite = false;
            fallbackReason = ex.getClass().getSimpleName() + ": " + ex.getMessage();
        }
    }

    /** Loads config and every month CSV, rebuilding the index. */
    public synchronized void load() throws IOException {
        config = FinanceConfigStore.normalize(storage.exists(configFile())
                ? configStore.fromJsonOrEmpty(storage.readString(configFile())) : new FinanceConfig());
        List<Transaction> all = scanAll();
        index.rebuild(all);
        mirror.clear();
        for (Transaction t : all) mirror.put(t.id(), t);
    }

    /* ------------------------------------------------------------------ */
    /* Configuration                                                       */
    /* ------------------------------------------------------------------ */

    public FinanceConfig config() { return config; }

    public List<Account> accounts() { return config.accounts == null ? List.of() : config.accounts; }

    public List<Category> categories() { return config.categories == null ? List.of() : config.categories; }

    public synchronized void saveConfig() throws IOException {
        config = FinanceConfigStore.normalize(config);
        StorageWrites.writeAtomically(storage, configFile(), configStore.toJson(config));
    }

    /** Summary shown by the import wizard before writing anything. */
    public record ImportCheck(int total, int accepted, int duplicates) {}

    /* ------------------------------------------------------------------ */
    /* Import rules                                                        */
    /* ------------------------------------------------------------------ */

    public synchronized List<ImportRule> importRules() {
        return new ArrayList<>(config.importRules == null ? List.of() : config.importRules);
    }

    /** Adds or replaces a rule with the same (case-insensitive) pattern. */
    public synchronized void addImportRule(String pattern, String category) throws IOException {
        String text = pattern == null ? "" : pattern.strip();
        if (text.isEmpty()) return;
        config = FinanceConfigStore.normalize(config);
        config.importRules.removeIf(r -> r.pattern().equalsIgnoreCase(text));
        config.importRules.add(new ImportRule(UUID.randomUUID().toString(), text, category));
        saveConfig();
        fireChanged();
    }

    public synchronized void removeImportRule(String id) throws IOException {
        config = FinanceConfigStore.normalize(config);
        if (config.importRules.removeIf(r -> r.id().equals(id))) {
            saveConfig();
            fireChanged();
        }
    }

    /** Applies the first matching saved rule, returning a copy when it changes. */
    public synchronized Transaction applyImportRules(Transaction transaction) {
        for (ImportRule rule : config.importRules == null ? List.<ImportRule>of() : config.importRules) {
            if (rule.matches(transaction.description())) {
                return transaction.withCategory(rule.category());
            }
        }
        return transaction;
    }

    public synchronized List<Transaction> applyImportRules(List<Transaction> incoming) {
        List<Transaction> result = new ArrayList<>(incoming.size());
        for (Transaction t : incoming) result.add(applyImportRules(t));
        return result;
    }

    public void addListener(Runnable listener) {
        if (listener != null) listeners.add(listener);
    }

    public void removeListener(Runnable listener) {
        listeners.remove(listener);
    }

    /* ------------------------------------------------------------------ */
    /* Transactions                                                        */
    /* ------------------------------------------------------------------ */

    public synchronized List<Transaction> month(YearMonth month) {
        return index.byMonth(month);
    }

    public synchronized List<Transaction> search(String query, int limit) {
        return FinanceSearch.search(mirror.values(), query, limit);
    }

    public synchronized List<Transaction> all() {
        List<Transaction> result = new ArrayList<>(mirror.values());
        result.sort(Comparator.comparing(Transaction::date).thenComparing(Transaction::createdAt));
        return result;
    }

    public synchronized void add(Transaction t) throws IOException {
        List<Transaction> monthList = readMonth(YearMonth.from(t.date()));
        monthList.add(t);
        writeMonth(YearMonth.from(t.date()), monthList);
        index.upsert(t);
        mirror.put(t.id(), t);
        fireChanged();
    }

    public synchronized void update(Transaction updated) throws IOException {
        Transaction old = mirror.get(updated.id());
        YearMonth oldMonth = old == null ? null : YearMonth.from(old.date());
        YearMonth newMonth = YearMonth.from(updated.date());

        if (old != null && oldMonth.equals(newMonth)) {
            List<Transaction> monthList = readMonth(newMonth);
            for (int i = 0; i < monthList.size(); i++) {
                if (monthList.get(i).id().equals(updated.id())) {
                    monthList.set(i, updated);
                    break;
                }
            }
            writeMonth(newMonth, monthList);
        } else {
            if (old != null) removeFromMonth(oldMonth, updated.id());
            List<Transaction> monthList = readMonth(newMonth);
            monthList.add(updated);
            writeMonth(newMonth, monthList);
        }
        index.upsert(updated);
        mirror.put(updated.id(), updated);
        fireChanged();
    }

    public synchronized void delete(String id) throws IOException {
        Transaction t = mirror.get(id);
        if (t == null) return;
        removeFromMonth(YearMonth.from(t.date()), id);
        index.remove(id);
        mirror.remove(id);
        fireChanged();
    }

    public synchronized Transaction get(String id) {
        return mirror.get(id);
    }

    public synchronized void duplicate(String id) throws IOException {
        Transaction t = mirror.get(id);
        if (t == null) return;
        Transaction copy = new Transaction(UUID.randomUUID().toString(), t.type(), t.date(), t.amountCents(),
                t.account(), t.category(), t.subcategory(), t.description(), t.notes(), t.tags(),
                t.attachment(), t.noteLink(), t.transferAccount(), t.parentId(), Instant.now());
        add(copy);
    }

    /** Links a transaction to a note (its relative vault path), used from a note. */
    public synchronized void linkNote(String id, String notePath) throws IOException {
        Transaction t = mirror.get(id);
        if (t == null) return;
        update(new Transaction(t.id(), t.type(), t.date(), t.amountCents(), t.account(), t.category(),
                t.subcategory(), t.description(), t.notes(), t.tags(), t.attachment(),
                notePath == null ? "" : notePath, t.transferAccount(), t.parentId(), t.createdAt()));
    }

    /**
     * Follows a renamed or moved note: every transaction linked to
     * {@code oldPath} is linked to {@code newPath}. Returns how many changed.
     */
    public synchronized int relinkNote(String oldPath, String newPath) throws IOException {
        if (oldPath == null || oldPath.isBlank() || newPath == null || newPath.isBlank()
                || oldPath.equals(newPath)) return 0;
        int changed = 0;
        for (Transaction t : List.copyOf(mirror.values())) {
            if (oldPath.equals(t.noteLink())) {
                linkNote(t.id(), newPath);
                changed++;
            }
        }
        return changed;
    }

    /** All transactions linked to the given note path, oldest first. */
    public synchronized List<Transaction> byNote(String notePath) {
        if (notePath == null || notePath.isBlank()) return List.of();
        List<Transaction> result = new ArrayList<>();
        for (Transaction t : mirror.values()) {
            if (notePath.equals(t.noteLink())) result.add(t);
        }
        result.sort(Comparator.comparing(Transaction::date).thenComparing(Transaction::createdAt));
        return result;
    }

    /* ------------------------------------------------------------------ */
    /* Accounts                                                            */
    /* ------------------------------------------------------------------ */

    public Account findAccount(String id) {
        for (Account a : accounts()) if (a.id().equals(id)) return a;
        return null;
    }

    public synchronized void addAccount(Account account) throws IOException {
        config = FinanceConfigStore.normalize(config);
        config.accounts.add(account);
        saveConfig();
        fireChanged();
    }

    public synchronized void renameAccount(String id, String newName) throws IOException {
        Account acc = findAccount(id);
        if (acc == null || newName == null || newName.isBlank() || acc.name().equals(newName)) return;
        config = FinanceConfigStore.normalize(config);
        String old = acc.name();
        config.accounts.replaceAll(a -> a.id().equals(id)
                ? new Account(a.id(), newName, a.currency(), a.initialBalanceCents(), a.icon(), a.archived()) : a);
        saveConfig();
        rewrite(t -> {
            if (t.account().equals(old)) return t.withAccount(newName);
            if (t.transferAccount().equals(old)) return t.withTransferAccount(newName);
            return t;
        });
        fireChanged();
    }

    public synchronized void setAccountArchived(String id, boolean archived) throws IOException {
        config = FinanceConfigStore.normalize(config);
        config.accounts.replaceAll(a -> a.id().equals(id)
                ? new Account(a.id(), a.name(), a.currency(), a.initialBalanceCents(), a.icon(), archived) : a);
        saveConfig();
        fireChanged();
    }

    /* ------------------------------------------------------------------ */
    /* Categories                                                          */
    /* ------------------------------------------------------------------ */

    public Category findCategory(String id) {
        for (Category c : categories()) if (c.id().equals(id)) return c;
        return null;
    }

    public synchronized void addCategory(Category category) throws IOException {
        config = FinanceConfigStore.normalize(config);
        config.categories.add(category);
        saveConfig();
        fireChanged();
    }

    public synchronized void renameCategory(String id, String newName) throws IOException {
        Category cat = findCategory(id);
        if (cat == null || newName == null || newName.isBlank() || cat.name().equals(newName)) return;
        config = FinanceConfigStore.normalize(config);
        String old = cat.name();
        config.categories.replaceAll(c -> c.id().equals(id)
                ? new Category(c.id(), newName, c.parentId(), c.icon(), c.order(), c.archived()) : c);
        config.importRules.replaceAll(r -> r.category().equals(old) ? r.withCategory(newName) : r);
        saveConfig();
        rewrite(t -> {
            if (t.category().equals(old)) return t.withCategory(newName);
            if (t.subcategory().equals(old)) return t.withSubcategory(newName);
            return t;
        });
        fireChanged();
    }

    public synchronized void setCategoryArchived(String id, boolean archived) throws IOException {
        config = FinanceConfigStore.normalize(config);
        config.categories.replaceAll(c -> c.id().equals(id)
                ? new Category(c.id(), c.name(), c.parentId(), c.icon(), c.order(), archived) : c);
        saveConfig();
        fireChanged();
    }

    /* ------------------------------------------------------------------ */
    /* Budgets                                                             */
    /* ------------------------------------------------------------------ */

    public synchronized List<Budget> budgets() {
        return new ArrayList<>(config.budgets == null ? List.of() : config.budgets);
    }

    public synchronized List<Budget> budgetsFor(YearMonth month) {
        List<Budget> result = new ArrayList<>();
        if (config.budgets == null) return result;
        for (Budget b : config.budgets) if (b != null && b.month() != null && b.month().equals(month)) result.add(b);
        return result;
    }

    /** Sets (or replaces) the monthly budget for a category, or the total when {@code categoryId} is blank. */
    public synchronized void setBudget(String categoryId, YearMonth month, long amountCents, boolean carryover) throws IOException {
        String key = categoryId == null ? "" : categoryId;
        config = FinanceConfigStore.normalize(config);
        config.budgets.removeIf(b -> b != null && month.equals(b.month()) && key.equals(b.categoryId()));
        config.budgets.add(new Budget(UUID.randomUUID().toString(), key, month, amountCents, carryover));
        saveConfig();
        fireChanged();
    }

    /** Removes a budget by id; returns {@code true} when a row was deleted. */
    public synchronized boolean removeBudget(String id) throws IOException {
        if (id == null || id.isBlank()) return false;
        config = FinanceConfigStore.normalize(config);
        if (!config.budgets.removeIf(b -> b != null && id.equals(b.id()))) return false;
        saveConfig();
        fireChanged();
        return true;
    }

    /**
     * Effective limit for a budget. When carryover is enabled, the unused part of
     * the previous month's budget for the same category is added, recursively.
     * Overspending never reduces the next month's limit.
     */
    public synchronized long budgetLimit(YearMonth month, Budget budget) {
        if (budget == null) return 0L;
        long limit = budget.amountCents();
        if (month == null) return limit;
        // It is the previous month's flag that decides whether its residual is
        // rolled into this month.
        Budget previous = budgetFor(month.minusMonths(1), budget.categoryId());
        if (previous == null || !previous.carryover()) return limit;
        long residual = budgetLimit(month.minusMonths(1), previous)
                - budgetSpent(month.minusMonths(1), budget.categoryId());
        return limit + Math.max(0L, residual);
    }

    private Budget budgetFor(YearMonth month, String categoryId) {
        String key = categoryId == null ? "" : categoryId;
        for (Budget b : config.budgets == null ? List.<Budget>of() : config.budgets) {
            if (b != null && month.equals(b.month()) && key.equals(b.categoryId())) return b;
        }
        return null;
    }

    public synchronized long budgetSpent(YearMonth month, String categoryId) {
        if (categoryId == null || categoryId.isBlank()) return index.expense(month);
        String name = categoryName(categoryId);
        return index.expenseByCategory(month).getOrDefault(name, 0L);
    }

    public String categoryName(String id) {
        Category c = findCategory(id);
        return c == null ? "" : c.name();
    }

    /* ------------------------------------------------------------------ */
    /* Recurrences                                                         */
    /* ------------------------------------------------------------------ */

    public synchronized List<Recurrence> recurrences() {
        return new ArrayList<>(config.recurrences == null ? List.of() : config.recurrences);
    }

    public synchronized void addRecurrence(Recurrence r) throws IOException {
        config = FinanceConfigStore.normalize(config);
        config.recurrences.add(r);
        saveConfig();
        fireChanged();
    }

    public synchronized void removeRecurrence(String id) throws IOException {
        config = FinanceConfigStore.normalize(config);
        if (config.recurrences.removeIf(r -> r.id().equals(id))) {
            saveConfig();
            fireChanged();
        }
    }

    /**
     * Materialises every due occurrence up to {@code today}, including periods the
     * app was closed (retroactive catch-up). Generated ids are deterministic per
     * occurrence, so re-running never creates duplicates. Returns how many were
     * materialised.
     */
    public synchronized int generateDue(LocalDate today) throws IOException {
        config = FinanceConfigStore.normalize(config);
        List<Transaction> toAdd = new ArrayList<>();
        for (Recurrence r : config.recurrences) {
            for (LocalDate date : occurrenceDates(r, today)) {
                String id = "rec:" + r.id() + ":" + date;
                if (mirror.containsKey(id)) continue;
                toAdd.add(materialize(r, id, date));
            }
        }
        if (toAdd.isEmpty()) return 0;
        return addToMonths(toAdd);
    }

    /**
     * Writes new transactions into their month files, then the index and the mirror. The
     * month map is linked: its rows keep their order and new ones follow, so a rewrite only
     * adds lines (and reads the same on every platform, the web build too).
     */
    private int addToMonths(List<Transaction> toAdd) throws IOException {
        Map<YearMonth, List<Transaction>> byMonth = new LinkedHashMap<>();
        for (Transaction t : toAdd) {
            byMonth.computeIfAbsent(YearMonth.from(t.date()), k -> new ArrayList<>()).add(t);
        }
        for (Map.Entry<YearMonth, List<Transaction>> e : byMonth.entrySet()) {
            Map<String, Transaction> byId = new LinkedHashMap<>();
            for (Transaction t : readMonth(e.getKey())) byId.put(t.id(), t);
            for (Transaction t : e.getValue()) byId.put(t.id(), t);
            writeMonth(e.getKey(), new ArrayList<>(byId.values()));
        }
        index.upsertAll(toAdd);
        for (Transaction t : toAdd) mirror.put(t.id(), t);
        fireChanged();
        return toAdd.size();
    }

    /* ------------------------------------------------------------------ */
    /* Import / export                                                     */
    /* ------------------------------------------------------------------ */

    /** Serialises a transaction list to the month-CSV format (without the month files). */
    public String toCsv(List<Transaction> transactions) {
        return csv.serialize(transactions == null ? List.of() : transactions);
    }

    /**
     * Imports transactions, skipping duplicates (same date, amount, account and
     * description) including duplicates inside {@code incoming}. Saved import
     * rules are applied first. Returns how many were actually added.
     */
    public synchronized int importTransactions(List<Transaction> incoming) throws IOException {
        if (incoming == null || incoming.isEmpty()) return 0;
        Set<String> keys = existingDedupeKeys();
        List<Transaction> toAdd = new ArrayList<>();
        for (Transaction raw : incoming) {
            Transaction t = applyImportRules(raw);
            String key = dedupeKey(t);
            if (key != null && !keys.add(key)) continue;
            toAdd.add(t);
        }
        if (toAdd.isEmpty()) return 0;
        return addToMonths(toAdd);
    }

    /**
     * Previews an import without writing: applies rules and counts how many rows
     * are new and how many duplicate the archive or an earlier row of the file.
     */
    public synchronized ImportCheck checkImport(List<Transaction> incoming) {
        if (incoming == null || incoming.isEmpty()) return new ImportCheck(0, 0, 0);
        Set<String> keys = existingDedupeKeys();
        int accepted = 0;
        int duplicates = 0;
        for (Transaction raw : incoming) {
            String key = dedupeKey(applyImportRules(raw));
            if (key == null) {
                accepted++;
            } else if (keys.add(key)) {
                accepted++;
            } else {
                duplicates++;
            }
        }
        return new ImportCheck(incoming.size(), accepted, duplicates);
    }

    private Set<String> existingDedupeKeys() {
        Set<String> keys = new HashSet<>();
        for (Transaction t : mirror.values()) {
            String key = dedupeKey(t);
            if (key != null) keys.add(key);
        }
        return keys;
    }

    private static String dedupeKey(Transaction t) {
        String description = t.description() == null ? "" : t.description().strip().toLowerCase(java.util.Locale.ROOT);
        if (description.isEmpty()) return null;
        return t.type() + "|" + t.date() + "|" + t.amountCents() + "|" + description + "|"
                + (t.account() == null ? "" : t.account().strip().toLowerCase(java.util.Locale.ROOT));
    }

    /* ------------------------------------------------------------------ */
    /* Reports and backups                                                 */
    /* ------------------------------------------------------------------ */

    /** Creates a ZIP snapshot in {@code Finanze/.backups} and returns its path. */
    public synchronized Path createBackup() throws IOException {
        saveConfig();
        return FinanceBackup.create(storage, folderName());
    }

    public synchronized List<FinanceBackup.Snapshot> backups() throws IOException {
        return FinanceBackup.list(storage, folderName());
    }

    /**
     * Restores a snapshot, creating a safety snapshot first, then reloads the
     * service. Returns the safety snapshot path.
     */
    public synchronized Path restoreBackup(Path snapshot) throws IOException {
        Path safety = FinanceBackup.restore(storage, folderName(), snapshot);
        reload();
        return safety;
    }

    public synchronized void deleteBackup(Path snapshot) throws IOException {
        FinanceBackup.delete(storage, folderName(), snapshot);
    }

    /** Reloads config and CSVs after an external operation and notifies listeners. */
    public synchronized void reload() throws IOException {
        load();
        fireChanged();
    }

    /** Occurrence dates from the start date up to {@code upTo}, clamping month ends correctly. */
    static List<LocalDate> occurrenceDates(Recurrence r, LocalDate upTo) {
        List<LocalDate> dates = new ArrayList<>();
        int anchorDay = r.startDate().getDayOfMonth();
        LocalDate d = r.startDate();
        int guard = 0;
        while (!d.isAfter(upTo) && guard++ < 100_000) {
            if (r.endDate() == null || !d.isAfter(r.endDate())) dates.add(d);
            d = nextOccurrence(d, r.frequency(), r.interval(), anchorDay);
        }
        return dates;
    }

    private static LocalDate nextOccurrence(LocalDate d, Recurrence.Frequency f, int interval, int anchorDay) {
        return switch (f) {
            case DAILY -> d.plusDays(interval);
            case WEEKLY -> d.plusWeeks(interval);
            case MONTHLY -> clampEndOfMonth(d.plusMonths(interval), anchorDay);
            case YEARLY -> clampEndOfMonth(d.plusYears(interval), anchorDay);
        };
    }

    private static LocalDate clampEndOfMonth(LocalDate target, int anchorDay) {
        return target.withDayOfMonth(Math.min(anchorDay, target.lengthOfMonth()));
    }

    private static Transaction materialize(Recurrence r, String id, LocalDate date) {
        Transaction t = r.template();
        return new Transaction(id, t.type(), date, t.amountCents(), t.account(), t.category(),
                t.subcategory(), t.description(), t.notes(), t.tags(), t.attachment(), t.noteLink(),
                t.transferAccount(), t.parentId(), Instant.now());
    }

    /** Applies a field rename to every matching transaction and rewrites the affected months. */
    private void rewrite(Function<Transaction, Transaction> updater) throws IOException {
        Map<YearMonth, Map<String, Transaction>> changed = new LinkedHashMap<>();
        for (Transaction t : new ArrayList<>(mirror.values())) {
            Transaction updated = updater.apply(t);
            if (updated == t) continue;
            mirror.put(updated.id(), updated);
            changed.computeIfAbsent(YearMonth.from(updated.date()), k -> new LinkedHashMap<>()).put(updated.id(), updated);
        }
        for (Map.Entry<YearMonth, Map<String, Transaction>> e : changed.entrySet()) {
            List<Transaction> month = readMonth(e.getKey());
            Map<String, Transaction> byId = new LinkedHashMap<>();
            for (Transaction t : month) byId.put(t.id(), t);
            byId.putAll(e.getValue());
            writeMonth(e.getKey(), new ArrayList<>(byId.values()));
        }
        if (!changed.isEmpty()) index.rebuild(new ArrayList<>(mirror.values()));
    }

    private void removeFromMonth(YearMonth month, String id) throws IOException {
        List<Transaction> monthList = readMonth(month);
        monthList.removeIf(t -> t.id().equals(id));
        writeMonth(month, monthList);
    }

    /* ------------------------------------------------------------------ */
    /* Aggregates                                                          */
    /* ------------------------------------------------------------------ */

    public synchronized long income(YearMonth month) { return index.income(month); }

    public synchronized long expense(YearMonth month) { return index.expense(month); }

    public synchronized Map<String, Long> expenseByCategory(YearMonth month) {
        return index.expenseByCategory(month);
    }

    public synchronized int size() { return index.size(); }

    public boolean isSqlite() { return sqlite; }

    public String fallbackReason() { return fallbackReason; }

    /* ------------------------------------------------------------------ */
    /* Files                                                               */
    /* ------------------------------------------------------------------ */

    /** The folder of the vault that holds the finance data, whose files only Finance may touch. */
    public String folderName() {
        String name = config.folderName;
        return name == null || name.isBlank() ? "Finanze" : name;
    }

    private String configFile() {
        return folderName() + "/.config.json";
    }

    private String monthFile(YearMonth month) {
        return folderName() + "/" + month.getYear() + "/" + month + ".csv";
    }

    private List<Transaction> readMonth(YearMonth month) throws IOException {
        String file = monthFile(month);
        return storage.exists(file) ? csv.parse(storage.readString(file)) : new ArrayList<>();
    }

    /** Writes atomically so a crash never leaves a truncated month file. */
    private void writeMonth(YearMonth month, List<Transaction> list) throws IOException {
        StorageWrites.writeAtomically(storage, monthFile(month), csv.serialize(list));
    }

    private List<Transaction> scanAll() throws IOException {
        String prefix = folderName() + "/";
        List<Transaction> result = new ArrayList<>();
        for (VaultStorage.Entry e : storage.walk()) {
            if (e.directory() || !e.path().startsWith(prefix) || !e.path().endsWith(".csv")) continue;
            try { result.addAll(csv.parse(storage.readString(e.path()))); } catch (IOException | RuntimeException ignored) {}
        }
        return result;
    }

    private void fireChanged() {
        for (Runnable listener : listeners) {
            try { listener.run(); } catch (RuntimeException ignored) {}
        }
    }

    @Override
    public synchronized void close() {
        index.close();
    }
}

package app.thot.finance;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * A single financial movement. Amounts are always positive integers in cents;
 * the sign is implied by {@link #type()}. Transfers carry the amount in the
 * source account's currency and name the destination in {@link #transferAccount()}.
 *
 * <p>{@code id} is a stable UUID used to de-duplicate across synchronized
 * copies; {@code parentId} links the legs of a split to their parent (legs are
 * excluded from totals, only the parent counts).
 */
public record Transaction(
        String id,
        TransactionType type,
        LocalDate date,
        long amountCents,
        String account,
        String category,
        String subcategory,
        String description,
        String notes,
        List<String> tags,
        String attachment,
        String noteLink,
        String transferAccount,
        String parentId,
        Instant createdAt) {

    public Transaction {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("id mancante");
        if (type == null) throw new IllegalArgumentException("tipo mancante");
        if (date == null) throw new IllegalArgumentException("data mancante");
        if (amountCents < 0) throw new IllegalArgumentException("importo negativo");
        account = account == null ? "" : account;
        category = category == null ? "" : category;
        subcategory = subcategory == null ? "" : subcategory;
        description = description == null ? "" : description;
        notes = notes == null ? "" : notes;
        tags = tags == null ? List.of() : List.copyOf(tags);
        attachment = attachment == null ? "" : attachment;
        noteLink = noteLink == null ? "" : noteLink;
        transferAccount = transferAccount == null ? "" : transferAccount;
        parentId = parentId == null ? "" : parentId;
    }

    public boolean isIncome() { return type == TransactionType.INCOME; }

    public boolean isExpense() { return type == TransactionType.EXPENSE; }

    public boolean isTransfer() { return type == TransactionType.TRANSFER; }

    /** True when this row is a leg of a split (never counted in totals). */
    public boolean isSplitLeg() { return !parentId.isBlank(); }

    public Transaction withAccount(String v) {
        return new Transaction(id, type, date, amountCents, v, category, subcategory,
                description, notes, tags, attachment, noteLink, transferAccount, parentId, createdAt);
    }

    public Transaction withTransferAccount(String v) {
        return new Transaction(id, type, date, amountCents, account, category, subcategory,
                description, notes, tags, attachment, noteLink, v, parentId, createdAt);
    }

    public Transaction withCategory(String v) {
        return new Transaction(id, type, date, amountCents, account, v, subcategory,
                description, notes, tags, attachment, noteLink, transferAccount, parentId, createdAt);
    }

    public Transaction withSubcategory(String v) {
        return new Transaction(id, type, date, amountCents, account, category, v,
                description, notes, tags, attachment, noteLink, transferAccount, parentId, createdAt);
    }
}

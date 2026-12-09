package app.thot.finance;

/** The three kinds of financial movements. A transfer never counts as income or expense. */
public enum TransactionType {

    INCOME("income"),
    EXPENSE("expense"),
    TRANSFER("transfer");

    private final String code;

    TransactionType(String code) {
        this.code = code;
    }

    /** Stable wire/CSV code. */
    public String code() {
        return code;
    }

    public static TransactionType fromCode(String code) {
        if (code == null) throw new IllegalArgumentException("Tipo nullo");
        for (TransactionType type : values()) {
            if (type.code.equals(code)) return type;
        }
        throw new IllegalArgumentException("Tipo sconosciuto: " + code);
    }

}

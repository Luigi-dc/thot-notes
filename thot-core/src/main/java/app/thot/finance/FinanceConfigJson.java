package app.thot.finance;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializer;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;

/**
 * The JSON form of {@link FinanceConfig}: pretty printed by Gson, dates and months as
 * ISO text. Kept apart from {@link FinanceConfigStore} so the web build, where Gson
 * cannot run, swaps these two methods for its own codec, which its parity test holds
 * to exactly this output.
 */
public final class FinanceConfigJson {

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .registerTypeAdapter(LocalDate.class, dateSerializer())
            .registerTypeAdapter(LocalDate.class, dateDeserializer())
            .registerTypeAdapter(YearMonth.class, yearMonthSerializer())
            .registerTypeAdapter(YearMonth.class, yearMonthDeserializer())
            .registerTypeAdapter(Instant.class, instantSerializer())
            .registerTypeAdapter(Instant.class, instantDeserializer())
            .create();

    private FinanceConfigJson() {}

    public static String toJson(FinanceConfig config) {
        return GSON.toJson(config);
    }

    /** Throws a RuntimeException when the text is not a valid configuration. */
    public static FinanceConfig fromJson(String json) {
        return GSON.fromJson(json, FinanceConfig.class);
    }

    private static JsonSerializer<LocalDate> dateSerializer() {
        return (src, type, ctx) -> new JsonPrimitive(src.toString());
    }

    private static JsonDeserializer<LocalDate> dateDeserializer() {
        return (json, type, ctx) -> LocalDate.parse(json.getAsString());
    }

    private static JsonSerializer<YearMonth> yearMonthSerializer() {
        return (src, type, ctx) -> new JsonPrimitive(src.toString());
    }

    private static JsonDeserializer<YearMonth> yearMonthDeserializer() {
        return (json, type, ctx) -> YearMonth.parse(json.getAsString());
    }

    private static JsonSerializer<Instant> instantSerializer() {
        return (src, type, ctx) -> new JsonPrimitive(src.toString());
    }

    private static JsonDeserializer<Instant> instantDeserializer() {
        return (json, type, ctx) -> Instant.parse(json.getAsString());
    }
}

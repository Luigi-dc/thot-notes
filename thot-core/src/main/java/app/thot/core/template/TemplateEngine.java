package app.thot.core.template;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * TemplateEngine expands dynamic variables in note templates.
 * Variables supported: {{title}}, {{date}}, {{date:format}}, {{time}}, {{yesterday}}, {{tomorrow}}
 */
public final class TemplateEngine {

    private TemplateEngine() {}

    public static String render(String templateContent, String title, LocalDateTime now) {
        if (templateContent == null) return "";
        if (title == null) title = "Senza titolo";
        if (now == null) now = LocalDateTime.now();

        LocalDate today = now.toLocalDate();
        LocalDate yesterday = today.minusDays(1);
        LocalDate tomorrow = today.plusDays(1);

        String result = templateContent;
        result = result.replace("{{title}}", title);
        result = result.replace("{{date}}", today.format(DateTimeFormatter.ISO_LOCAL_DATE));
        result = result.replace("{{date:DD/MM/YYYY}}", today.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
        result = result.replace("{{date:YYYY-MM-DD}}", today.format(DateTimeFormatter.ISO_LOCAL_DATE));
        result = result.replace("{{time}}", now.format(DateTimeFormatter.ofPattern("HH:mm")));
        result = result.replace("{{yesterday}}", yesterday.format(DateTimeFormatter.ISO_LOCAL_DATE));
        result = result.replace("{{tomorrow}}", tomorrow.format(DateTimeFormatter.ISO_LOCAL_DATE));

        return result;
    }
}

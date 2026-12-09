package app.thot.core.export;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PlainTextExportTest {

    @Test
    void headingsTasksAndListsReadAsText() {
        String body = """
                # Spesa

                ## Da prendere ##
                - [ ] latte
                - [x] pane
                  * integrale
                + uova
                ---
                fine
                """;
        assertEquals("Spesa\n\nDa prendere\n☐ latte\n☑ pane\n  • integrale\n• uova\n—\nfine\n",
                PlainTextExport.of(body));
    }

    @Test
    void linksShowTheirTextAndAddress() {
        String body = "Vedi [[Progetto|il progetto]], [[Idee#Lista]], [[#Sopra]] e "
                + "[sito](https://a.org) o [https://b.org](https://b.org) o [Wiki](<https://w.org/x_(y)>).";
        assertEquals("Vedi il progetto, Idee, Sopra e sito https://a.org o https://b.org o Wiki https://w.org/x_(y).\n",
                PlainTextExport.of(body));
    }

    @Test
    void imagesGoAndTheirEmptyLinesWithThem() {
        String body = "prima\n![[Allegati/foto.jpg]]\n![alt](img.png) dopo\n";
        assertEquals("prima\n dopo\n", PlainTextExport.of(body));
    }

    @Test
    void emphasisAndEscapesAreDropped() {
        assertEquals("molto importante, *poco*, [a] e 1*2\n",
                PlainTextExport.of("**molto** __importante__, *poco*, \\[a\\] e 1\\*2"));
    }

    @Test
    void codeKeepsItsLinesWithoutFences() {
        assertEquals("prova:\n  # non un titolo\n  - non un elenco\n",
                PlainTextExport.of("prova:\n```java\n  # non un titolo\n  - non un elenco\n```\n"));
    }

    @Test
    void calloutsShowTheirTitle() {
        assertEquals("Attenzione\n> testo\nNote\n> altro\n",
                PlainTextExport.of("> [!warning] Attenzione\n> testo\n> [!NOTE]\n> altro"));
    }

    @Test
    void financeBlocksNeverLeave() {
        String body = "Mese\n\n```thot-finance\nsaldo: 1200\n```\n\n\n\ndopo\n~~~ thot-finance mese\nx\n~~~\n";
        assertEquals("Mese\n\ndopo\n", PlainTextExport.of(body));
        assertEquals("Mese\n\n\n\n\ndopo\n", PlainTextExport.withoutFinance(body));
        assertEquals("a\n```js\nb\n```", PlainTextExport.withoutFinance("a\n```js\nb\n```"));
    }

    @Test
    void windowsBreaksAndBlankLinesAreTidied() {
        assertEquals("a\n\nb\n", PlainTextExport.of("a\r\n\r\n\r\n\r\nb\r\n"));
    }
}

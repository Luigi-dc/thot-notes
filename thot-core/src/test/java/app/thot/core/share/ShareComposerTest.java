package app.thot.core.share;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ShareComposerTest {

    private static SharedContent text(String subject, String text) {
        return new SharedContent(subject, text, List.of());
    }

    @Test
    void anAddressWithASubjectBecomesANamedLink() {
        String block = ShareComposer.block(text("Una [prova]", "https://example.org/a?b=1"), List.of());
        assertEquals("- [Una \\[prova\\]](https://example.org/a?b=1)\n", block);
    }

    @Test
    void anAddressAloneIsALinkNamedByItself() {
        assertEquals("- [https://example.org](https://example.org)\n",
                ShareComposer.block(text("", " https://example.org "), List.of()));
    }

    @Test
    void addressesInTextBecomeLinks() {
        assertEquals("guarda [https://youtu.be/abc\\_d](https://youtu.be/abc_d). Bello!\n",
                ShareComposer.block(text("", "guarda https://youtu.be/abc_d. Bello!"), List.of()));
        assertEquals("(vedi [https://a.org/x](https://a.org/x))\n",
                ShareComposer.block(text("", "(vedi https://a.org/x)"), List.of()));
        assertEquals("[https://en.wikipedia.org/wiki/Thot\\_(dio)](<https://en.wikipedia.org/wiki/Thot_(dio)>) e altro\n",
                ShareComposer.block(text("", "https://en.wikipedia.org/wiki/Thot_(dio) e altro"), List.of()));
    }

    @Test
    void addressesAlreadyLinkedAreLeftAlone() {
        String written = "[sito](https://a.org) e <https://b.org> e [https://c.org](https://c.org)";
        assertEquals(written + "\n", ShareComposer.block(text("", written), List.of()));
    }

    @Test
    void anAddressWithParenthesesIsKeptWhole() {
        String block = ShareComposer.block(text("Wiki", "https://en.wikipedia.org/wiki/Thot_(dio)"), List.of());
        assertEquals("- [Wiki](<https://en.wikipedia.org/wiki/Thot_(dio)>)\n", block);
    }

    @Test
    void textKeepsItsLines() {
        assertEquals("riga uno\nriga due\n", ShareComposer.block(text("", "riga uno\r\nriga due"), List.of()));
    }

    @Test
    void aSubjectNotInTheTextIsShownAboveIt() {
        String block = ShareComposer.block(text("Oggetto", "corpo"), List.of());
        assertEquals("**Oggetto**\n\ncorpo\n", block);
        assertEquals("Oggetto e corpo\n", ShareComposer.block(text("Oggetto", "Oggetto e corpo"), List.of()));
    }

    @Test
    void filesFollowTheText() {
        String block = ShareComposer.block(text("", "guarda"), List.of(
                ShareComposer.reference("attachments/foto.jpg", "foto.jpg"),
                ShareComposer.reference("attachments\\doc.pdf", "doc.pdf")));
        assertEquals("guarda\n\n![[attachments/foto.jpg]]\n[[attachments/doc.pdf|doc.pdf]]\n", block);
    }

    @Test
    void appendLeavesOneEmptyLineAndKeepsWindowsBreaks() {
        assertEquals("# A\n\nx\n", ShareComposer.appendTo("# A\n\n\n", "x\n"));
        assertEquals("x\n", ShareComposer.appendTo("", "x\n"));
        assertEquals("# A\r\n\r\nx\r\ny\r\n", ShareComposer.appendTo("# A\r\n", "x\ny\n"));
    }

    @Test
    void titleComesFromSubjectThenTextThenFile() {
        assertEquals("Oggetto", ShareComposer.title(text("Oggetto\n", "x"), "Condiviso"));
        assertEquals("Prima riga", ShareComposer.title(text("", "\n# Prima riga\nseconda"), "Condiviso"));
        assertEquals("Condiviso", ShareComposer.title(text("", "https://example.org"), "Condiviso"));
        SharedContent photo = new SharedContent("", "", List.of(new SharedContent.Attachment("IMG_1.jpg", Path.of("/c/1"))));
        assertEquals("IMG_1", ShareComposer.title(photo, "Condiviso"));
    }

    @Test
    void theBridgeFileRoundTrips() {
        SharedContent content = new SharedContent("s\tt", "a\\b\nc\r\nd",
                List.of(new SharedContent.Attachment("x y.png", Path.of("/cache/share/1"))));
        SharedContent read = SharedContent.parse(content.serialize());
        assertEquals(content, read);
        assertTrue(SharedContent.parse("junk\nfile\tonly-name\n").isEmpty());
    }
}

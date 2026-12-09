package app.thot.ui.platform;

import app.thot.core.share.SharedContent;
import app.thot.platform.Platform;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.util.Duration;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * What another app shares with Thot. MainActivity's ThotShare copies the shared
 * files into the app cache and writes the share to a file; this takes it once
 * Thot can show it (a vault open, the lock down, no sheet already open), so a
 * share made while Thot was closed or locked waits for that moment.
 */
public final class AndroidShare {

    private static final String INCOMING_FILE = "thot_share_incoming.txt";

    private static Timeline poll;

    private AndroidShare() {}

    public static void install(BooleanSupplier ready, Consumer<SharedContent> receiver) {
        if (!Platform.isMobile() || poll != null) return;
        File file = new File(new File(System.getProperty("user.home", "."), "files"), INCOMING_FILE);
        poll = new Timeline(new KeyFrame(Duration.millis(300), event -> {
            if (!file.isFile() || !ready.getAsBoolean()) return;
            String body;
            try {
                body = Files.readString(file.toPath(), StandardCharsets.UTF_8);
            } catch (Exception unreadable) {
                return;
            }
            file.delete();
            SharedContent content = SharedContent.parse(body);
            if (!content.isEmpty()) receiver.accept(content);
        }));
        poll.setCycleCount(Animation.INDEFINITE);
        poll.play();
    }
}

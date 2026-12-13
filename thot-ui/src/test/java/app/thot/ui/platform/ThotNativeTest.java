package app.thot.ui.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class ThotNativeTest {

    @Test
    void anAppInstalledFromAnAppBundleIsSearchedInItsSplits() {
        String dir = "/data/app/~~x==/thot.notes-y==/";
        List<String> maps = List.of(
                "7000-8000 r--p 00000000 fd:00 1 " + dir + "base.apk",
                "8000-9000 r-xp 00001000 fd:00 2 " + dir + "split_config.arm64_v8a.apk",
                "9000-a000 r--p 00000000 fd:00 2 " + dir + "split_config.arm64_v8a.apk",
                "a000-b000 r--p 00000000 fd:00 3 /system/framework/framework.jar",
                "b000-c000 r--p 00000000 00:00 0 [anon:x]");

        assertEquals(List.of(dir + "base.apk", dir + "split_config.arm64_v8a.apk"), ThotNative.apks(maps));
    }
}

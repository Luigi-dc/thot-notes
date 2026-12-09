/* Contents/MacOS/Thot: replaces itself with the bundled Java. A real executable, not a
   script, because a script's signature lives in extended attributes that a ZIP loses. */
#include <libgen.h>
#include <limits.h>
#include <mach-o/dyld.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

int main(int argc, char **argv) {
    char self[PATH_MAX], real[PATH_MAX];
    uint32_t size = sizeof(self);
    if (_NSGetExecutablePath(self, &size) != 0 || realpath(self, real) == NULL) return 1;
    /* .../Thot.app/Contents/MacOS/Thot -> .../Thot.app/Contents */
    char *contents = dirname(dirname(real));

    char java[PATH_MAX], modules[PATH_MAX], classes[PATH_MAX], icon[PATH_MAX];
    snprintf(java, sizeof(java), "%s/runtime/bin/java", contents);
    snprintf(modules, sizeof(modules), "%s/app/javafx", contents);
    snprintf(classes, sizeof(classes), "%s/app/lib/*", contents);
    snprintf(icon, sizeof(icon), "-Xdock:icon=%s/Resources/thot.icns", contents);

    char *fixed[] = {java, "-Xdock:name=Thot", icon, "--module-path", modules,
        "--add-modules", "javafx.controls", "-cp", classes,
        "-Dprism.lcdtext=false", "-Dfile.encoding=UTF-8", "app.thot.desktop.DesktopLauncher"};
    int count = sizeof(fixed) / sizeof(fixed[0]);
    char **all = calloc(count + argc, sizeof(char *));
    memcpy(all, fixed, sizeof(fixed));
    for (int i = 1; i < argc; i++) all[count + i - 1] = argv[i];
    execv(java, all);
    perror("Thot");
    return 1;
}

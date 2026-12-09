package app.thot.desktop;

import app.thot.ui.app.ThotApp;

/** Desktop entry point. Packaging is handled by scripts/package-appimage.sh and scripts/package-flatpak.sh. */
public final class DesktopLauncher extends ThotApp {

    public static void main(String[] args) {
        launch(args);
    }
}

package app.thot.ui.app;

import app.thot.core.storage.AtomicFileWriter;
import app.thot.core.sync.SyncDevices;
import app.thot.core.sync.SyncService;
import app.thot.core.sync.SyncSession;
import app.thot.core.sync.radio.LinuxRadio;
import app.thot.core.sync.radio.NearbyRadio;
import app.thot.ui.i18n.I18n;
import app.thot.ui.platform.AndroidVisibility;
import javafx.application.Platform;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.SimpleIntegerProperty;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Runs Thot's sync service while the app is open and turns its events into
 * toasts, dialogs and a refreshed note list. All public methods are called on
 * the JavaFX thread; network work runs on the context's I/O executor.
 */
public final class SyncController {

    private static final long FIND_MS = 4_000;
    private static final long PAIR_FIND_MS = 12_000;

    private final AppContext context;
    private final AppShell shell;
    private final I18n i18n;
    private final SyncDevices devices;
    private final SyncService service;
    /** Bumped on the FX thread whenever devices or their state change. */
    private final IntegerProperty changes = new SimpleIntegerProperty();
    private Consumer<Boolean> pairingClosed;
    private final NearbyRadio nearbyRadio;
    private boolean leftToBackground;

    SyncController(AppContext context, AppShell shell) {
        this.context = context;
        this.shell = shell;
        this.i18n = context.i18n();
        this.devices = new SyncDevices(ThotApp.dataDirectory().resolve("sync-devices.properties"), defaultName());
        this.service = new SyncService(devices, this::openVault, new Events());
        service.setAutomatic(isAutomatic());
        nearbyRadio = app.thot.platform.Platform.isMobile() ? null : LinuxRadio.createIfAvailable();
        service.setRadio(isRadioUsed() ? nearbyRadio : null);
        context.setSaveHandler(path -> service.noteChanged());
        AndroidVisibility.setListener(this::appHidden);
        try {
            service.start();
        } catch (IOException | RuntimeException e) {
            // No network permission or no interface: the settings page says so.
        }
    }

    private String defaultName() {
        if (app.thot.platform.Platform.isMobile()) return i18n.t("sync.defaultPhone");
        try {
            String host = InetAddress.getLocalHost().getHostName();
            if (host != null && !host.isBlank() && !host.equals("localhost")) return host;
        } catch (IOException | RuntimeException ignored) {
            // Fall back to a generic name.
        }
        return i18n.t("sync.defaultComputer");
    }

    private SyncSession.Local openVault() {
        if (!context.hasVault()) return null;
        String name = context.vault().config().name();
        return new SyncSession.Local(devices.id(), devices.name(), context.vault().storage(),
                name == null || name.isBlank() ? String.valueOf(context.vault().root().getFileName()) : name);
    }

    public IntegerProperty changesProperty() { return changes; }

    public boolean isAvailable() { return service.isRunning(); }

    public String deviceName() { return devices.name(); }

    public List<SyncDevices.Peer> peers() { return devices.peers(); }

    public boolean hasPeers() { return !devices.peers().isEmpty(); }

    public boolean isNearby(String peerId) { return service.isNearby(peerId); }

    /** True until this vault has synced with that device: that one needs a common network. */
    public boolean needsFirstSync(String peerId) {
        return context.hasVault()
                && new app.thot.core.sync.SyncState(context.vault().storage()).base(peerId).generation() == 0;
    }

    public boolean isAutomatic() { return context.settings().getBoolean("sync.auto", true); }

    public void setAutomatic(boolean automatic) {
        context.settings().setBoolean("sync.auto", automatic);
        context.settings().save();
        service.setAutomatic(automatic);
    }

    /** Whether the phone keeps syncing with Thot closed. */
    public boolean isBackgroundUsed() { return context.settings().getBoolean("sync.background", false); }

    public void setBackgroundUsed(boolean used) {
        context.settings().setBoolean("sync.background", used);
        context.settings().save();
        // Tells the Android side, which also asks for what it needs now.
        Path flag = Path.of(System.getProperty("user.home", "."), "files", "thot_sync_background");
        try {
            if (used) AtomicFileWriter.writeAtomically(flag, i18n.t("sync.backgroundNotice"));
            else Files.deleteIfExists(flag);
        } catch (IOException e) {
            System.err.println("[sync] background: " + e.getMessage());
        }
    }

    /** With the option on, a hidden app leaves the sync to the background process. */
    private void appHidden(boolean hidden) {
        if (!isBackgroundUsed()) return;
        if (hidden) {
            shell.flushEditor();
            service.close();
            leftToBackground = true;
        } else if (leftToBackground) {
            leftToBackground = false;
            try {
                service.start();
            } catch (IOException | RuntimeException e) {
                System.err.println("[sync] restart: " + e);
            }
            context.refreshAsync();
            reloadFinance();
            shell.checkOpenNote();
            changed();
        }
    }

    public void rename(String name) {
        try {
            devices.rename(name);
        } catch (IOException e) {
            shell.showToast(i18n.f("error.generic", e.getMessage()), true);
        }
        changed();
    }

    public void unpair(SyncDevices.Peer peer) {
        try {
            devices.unpair(peer.id());
        } catch (IOException e) {
            shell.showToast(i18n.f("error.generic", e.getMessage()), true);
        }
        changed();
    }

    /** True on a computer that can reach a nearby phone over Bluetooth. */
    public boolean hasRadio() { return nearbyRadio != null; }

    public boolean isRadioUsed() { return context.settings().getBoolean("sync.radio", true); }

    public void setRadioUsed(boolean used) {
        context.settings().setBoolean("sync.radio", used);
        context.settings().save();
        service.setRadio(used ? nearbyRadio : null);
    }

    /* --- pairing --------------------------------------------------------- */

    /**
     * Shows a code here. {@code onClosed} gets true when another device paired
     * with it, false when it expired or got too many wrong tries.
     */
    public String showCode(Consumer<Boolean> onClosed) {
        pairingClosed = onClosed;
        return service.openPairing();
    }

    public void cancelCode() {
        pairingClosed = null;
        service.closePairing();
    }

    public void enterCode(String code) {
        shell.showToast(i18n.t("sync.pairing"), false);
        background(() -> {
            try {
                SyncDevices.Peer peer = service.pairWithCode(code, PAIR_FIND_MS);
                Platform.runLater(() -> offerFirstSync(peer));
            } catch (IOException e) {
                String reason = e.getMessage() != null && e.getMessage().contains("codes do not match")
                        ? i18n.t("sync.pairWrongCode") : i18n.t("sync.pairNotFound");
                Platform.runLater(() -> shell.showToast(i18n.f("sync.pairFailed", reason), true));
            }
        });
    }

    private void offerFirstSync(SyncDevices.Peer peer) {
        changed();
        shell.overlays().confirm(i18n.f("sync.pairedTitle", peer.name()), i18n.t("sync.pairedBody"),
                i18n.t("sync.syncNow"), false, () -> syncWith(peer));
    }

    /* --- sync ------------------------------------------------------------ */

    /** Syncs with every paired device that is reachable now. */
    public void syncAll() {
        List<SyncDevices.Peer> peers = devices.peers();
        if (peers.isEmpty() || !context.hasVault()) return;
        shell.flushEditor();
        background(() -> {
            boolean any = false;
            for (SyncDevices.Peer peer : peers) {
                if (!service.isNearby(peer.id())) continue;
                any = true;
                runSync(peer, SyncSession.Mode.MANUAL);
            }
            if (!any) Platform.runLater(() -> shell.showToast(i18n.t("sync.noneNearby"), true));
        });
    }

    public void syncWith(SyncDevices.Peer peer) {
        syncWith(peer, SyncSession.Mode.MANUAL);
    }

    private void syncWith(SyncDevices.Peer peer, SyncSession.Mode mode) {
        if (!context.hasVault()) return;
        shell.flushEditor();
        background(() -> runSync(peer, mode));
    }

    /** A first copy can take minutes: not on the executor that saves notes. */
    private static void background(Runnable work) {
        Thread thread = new Thread(work, "thot-sync-user");
        thread.setDaemon(true);
        thread.start();
    }

    /** On a background thread. */
    private void runSync(SyncDevices.Peer peer, SyncSession.Mode mode) {
        Platform.runLater(() -> shell.showToast(i18n.f("sync.running", peer.name()), false));
        try {
            SyncSession.Result result = service.syncWith(peer.id(), mode, FIND_MS);
            if (result.outcome() == SyncSession.Outcome.DIFFERENT_VAULTS) {
                Platform.runLater(() -> shell.overlays().confirm(i18n.t("sync.mergeTitle"),
                        i18n.f("sync.mergeBody", result.peerName(), result.peerVaultName()),
                        i18n.t("sync.merge"), false, () -> syncWith(peer, SyncSession.Mode.MERGE)));
            }
        } catch (IOException e) {
            if (e.getMessage() != null && e.getMessage().endsWith("is not on this network")) {
                String key = needsFirstSync(peer.id()) ? "sync.firstNotNearby" : "sync.notNearby";
                Platform.runLater(() -> shell.showToast(i18n.f(key, peer.name()), true));
            }
            // Other failures are reported by Events.syncFailed.
        }
    }

    /** Finance keeps its settings and transactions in memory: read the synced files again. */
    private void reloadFinance() {
        app.thot.finance.FinanceService finance = context.finance();
        if (finance == null) return;
        context.io().submit(() -> {
            try {
                finance.reload();
            } catch (IOException | RuntimeException e) {
                Platform.runLater(() -> shell.showToast(i18n.f("error.generic", e.getMessage()), true));
            }
        });
    }

    private void changed() {
        changes.set(changes.get() + 1);
    }

    public void close() {
        service.close();
    }

    /** Service events, on network threads. */
    private final class Events implements SyncService.Listener {

        @Override
        public void beforeIncomingSync(String peerName) {
            saveOpenNote();
        }

        @Override
        public void progress(String phase, long done, long total) {
            // Text typed during the transfer reaches the disk now: the sync then
            // sees the file changed and leaves it for next time.
            if ("apply".equals(phase)) saveOpenNote();
        }

        /** Saves the note being edited, from a network thread. */
        private void saveOpenNote() {
            CountDownLatch saved = new CountDownLatch(1);
            Platform.runLater(() -> {
                try {
                    shell.flushEditor();
                } finally {
                    saved.countDown();
                }
            });
            try {
                saved.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        @Override
        public void vaultState(String vaultId, String digest) {
            if (!app.thot.platform.Platform.isMobile()) return;
            // ThotRadio (Android side) announces the phone while this has content.
            java.nio.file.Path file = java.nio.file.Path.of(System.getProperty("user.home", "."), "files", "thot_radio_state");
            try {
                app.thot.core.storage.AtomicFileWriter.writeAtomically(file,
                        vaultId.isEmpty() ? "" : vaultId + "\n" + digest);
            } catch (IOException e) {
                System.err.println("[sync] radio state: " + e.getMessage());
            }
        }

        @Override
        public void syncFinished(SyncSession.Result result) {
            if (result.outcome() != SyncSession.Outcome.SYNCED) return;
            Platform.runLater(() -> {
                // An automatic sync that changed nothing here stays silent.
                if (result.automatic() && result.changedNothing()) {
                    changed();
                    return;
                }
                String message = result.changedNothing()
                        ? i18n.f("sync.upToDate", result.peerName())
                        : i18n.f("sync.done", result.peerName(), result.written(), result.deleted());
                if (result.conflicts() > 0) message += " " + i18n.f("sync.conflicts", result.conflicts());
                shell.showToast(message, false);
                if (!result.changedNothing()) {
                    context.refreshAsync();
                    reloadFinance();
                    shell.checkOpenNote();
                }
                changed();
            });
        }

        @Override
        public void syncFailed(String peerName, String message) {
            Platform.runLater(() -> shell.showToast(i18n.f("sync.failed", peerName, message), true));
        }

        @Override
        public void paired(SyncDevices.Peer peer) {
            Platform.runLater(() -> {
                Consumer<Boolean> callback = pairingClosed;
                pairingClosed = null;
                if (callback != null) {
                    callback.accept(true);
                    shell.showToast(i18n.f("sync.paired", peer.name()), false);
                }
                changed();
            });
        }

        @Override
        public void pairingClosed(boolean tooManyAttempts) {
            Platform.runLater(() -> {
                Consumer<Boolean> callback = pairingClosed;
                pairingClosed = null;
                if (callback != null) callback.accept(false);
                shell.showToast(i18n.t(tooManyAttempts ? "sync.codeTooMany" : "sync.codeExpired"), true);
            });
        }
    }
}

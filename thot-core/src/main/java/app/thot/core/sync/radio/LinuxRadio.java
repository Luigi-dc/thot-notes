package app.thot.core.sync.radio;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.Closeable;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * {@link NearbyRadio} on Linux through the system's own tools: BlueZ
 * (bluetoothctl for scanning, busctl for GATT) and NetworkManager (nmcli).
 * No extra library; a system without them simply has no radio.
 */
public final class LinuxRadio implements NearbyRadio {

    private static final String PROFILE = "thot-sync-temporary";
    private static final long COMMAND_S = 40;
    private static final long BACK_HOME_MS = 15_000;

    private LinuxRadio() {}

    /** A radio when this is a Linux system with Bluetooth and NetworkManager, else null. */
    public static NearbyRadio createIfAvailable() {
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("linux")) return null;
        // The sandbox has none of the tools below, but it can reach the same services.
        if (Files.exists(Path.of("/.flatpak-info"))) return HelperRadio.createIfAvailable();
        try {
            if (!run("bluetoothctl", "--version").ok() || !run("busctl", "--version").ok()
                    || !run("nmcli", "--version").ok() || wifiDevice() == null) return null;
            // Left behind if Thot was killed while on a temporary network.
            run("nmcli", "connection", "delete", PROFILE);
            return new LinuxRadio();
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /* --- Bluetooth ------------------------------------------------------- */

    @Override
    public List<Link> scan(long timeoutMs) throws IOException {
        if (!run("bluetoothctl", "show").out().contains("Powered: yes")) return List.of();
        // BlueZ stops a scan when the client that started it goes away, so one
        // bluetoothctl stays open for the whole scan.
        Process scanner = new ProcessBuilder("bluetoothctl").redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        List<String> found = new ArrayList<>();
        try (OutputStream in = scanner.getOutputStream()) {
            in.write(("menu scan\ntransport le\nuuids " + RadioProtocol.SERVICE + "\nback\nscan on\n")
                    .getBytes(StandardCharsets.US_ASCII));
            in.flush();
            long until = System.currentTimeMillis() + timeoutMs;
            while (System.currentTimeMillis() < until && found.isEmpty()) {
                sleep(300);
                found = heardNow();
            }
            in.write("scan off\nquit\n".getBytes(StandardCharsets.US_ASCII));
            in.flush();
        } catch (IOException closedEarly) {
            // bluetoothctl quit by itself; use what it found.
        } finally {
            try {
                if (!scanner.waitFor(2, TimeUnit.SECONDS)) scanner.destroy();
            } catch (InterruptedException e) {
                scanner.destroy();
                Thread.currentThread().interrupt();
            }
        }
        List<Link> links = new ArrayList<>();
        for (String device : found) {
            try {
                links.add(connect(device));
            } catch (IOException e) {
                // A stale address or a device gone out of range; the next pass retries.
            }
        }
        return links;
    }

    /** Devices with Thot's service heard by the running scan (only they carry an RSSI). */
    private List<String> heardNow() throws IOException {
        List<String> devices = new ArrayList<>();
        for (Map.Entry<String, JsonElement> object : objects().entrySet()) {
            JsonObject interfaces = object.getValue().getAsJsonObject();
            if (!interfaces.has("org.bluez.Device1")) continue;
            JsonObject device = interfaces.getAsJsonObject("org.bluez.Device1");
            if (!device.has("RSSI") || !device.has("UUIDs")) continue;
            for (JsonElement uuid : device.getAsJsonObject("UUIDs").getAsJsonArray("data")) {
                if (RadioProtocol.SERVICE.equalsIgnoreCase(uuid.getAsString())) devices.add(object.getKey());
            }
        }
        return devices;
    }

    private static JsonObject objects() throws IOException {
        Result result = run("busctl", "--json=short", "call", "org.bluez", "/",
                "org.freedesktop.DBus.ObjectManager", "GetManagedObjects");
        if (!result.ok()) throw new IOException("BlueZ is not answering");
        return JsonParser.parseString(result.out()).getAsJsonObject().getAsJsonArray("data").get(0).getAsJsonObject();
    }

    private Link connect(String device) throws IOException {
        Result connected = run("busctl", "--timeout=20", "call", "org.bluez", device, "org.bluez.Device1", "Connect");
        if (!connected.ok()) throw new IOException("Connect failed: " + connected.out());
        long until = System.currentTimeMillis() + 15_000;
        while (System.currentTimeMillis() < until) {
            Map<String, String> characteristics = new HashMap<>();
            boolean resolved = false;
            for (Map.Entry<String, JsonElement> object : objects().entrySet()) {
                JsonObject interfaces = object.getValue().getAsJsonObject();
                if (object.getKey().equals(device) && interfaces.has("org.bluez.Device1")) {
                    JsonObject properties = interfaces.getAsJsonObject("org.bluez.Device1");
                    resolved = properties.has("ServicesResolved")
                            && properties.getAsJsonObject("ServicesResolved").get("data").getAsBoolean();
                }
                if (object.getKey().startsWith(device + "/") && interfaces.has("org.bluez.GattCharacteristic1")) {
                    String uuid = interfaces.getAsJsonObject("org.bluez.GattCharacteristic1")
                            .getAsJsonObject("UUID").get("data").getAsString();
                    characteristics.put(uuid.toLowerCase(Locale.ROOT), object.getKey());
                }
            }
            if (resolved && characteristics.containsKey(RadioProtocol.DEVICE)) {
                return new BusLink(device, characteristics);
            }
            sleep(200);
        }
        run("busctl", "call", "org.bluez", device, "org.bluez.Device1", "Disconnect");
        throw new IOException("Thot's service not found");
    }

    private record BusLink(String device, Map<String, String> characteristics) implements Link {

        @Override
        public byte[] read(String characteristic) throws IOException {
            Result result = run("busctl", "--json=short", "call", "org.bluez", path(characteristic),
                    "org.bluez.GattCharacteristic1", "ReadValue", "a{sv}", "0");
            if (!result.ok()) throw new IOException("Read failed: " + result.out());
            var data = JsonParser.parseString(result.out()).getAsJsonObject().getAsJsonArray("data")
                    .get(0).getAsJsonArray();
            byte[] value = new byte[data.size()];
            for (int i = 0; i < value.length; i++) value[i] = (byte) data.get(i).getAsInt();
            return value;
        }

        @Override
        public void write(String characteristic, byte[] value) throws IOException {
            List<String> command = new ArrayList<>(List.of("busctl", "call", "org.bluez", path(characteristic),
                    "org.bluez.GattCharacteristic1", "WriteValue", "aya{sv}", String.valueOf(value.length)));
            for (byte b : value) command.add(String.valueOf(b & 0xFF));
            command.addAll(List.of("1", "type", "s", "request"));
            Result result = run(command.toArray(new String[0]));
            if (!result.ok()) throw new IOException("Write failed: " + result.out());
        }

        @Override
        public void close() {
            try {
                run("busctl", "call", "org.bluez", device, "org.bluez.Device1", "Disconnect");
            } catch (IOException ignored) {
                // Already gone.
            }
        }

        private String path(String characteristic) throws IOException {
            String path = characteristics.get(characteristic);
            if (path == null) throw new IOException("Missing characteristic");
            return path;
        }
    }

    /* --- Wi-Fi ----------------------------------------------------------- */

    @Override
    public Closeable joinNetwork(String ssid, String password) throws IOException {
        String device = wifiDevice();
        if (device == null) throw new IOException("No Wi-Fi device");
        String home = activeConnection(device);
        run("nmcli", "connection", "delete", PROFILE);
        Closeable back = () -> leave(device, home);
        // The password goes through a private file, not the command line that
        // any local user can read.
        Path passwords = Files.createTempFile("thot-sync-", ".net");
        try {
            Files.writeString(passwords, "802-11-wireless-security.psk:" + password + "\n");
            Result added = run("nmcli", "connection", "add", "type", "wifi", "con-name", PROFILE, "ifname", device,
                    "ssid", ssid, "connection.autoconnect", "no", "wifi-sec.key-mgmt", "wpa-psk",
                    "wifi-sec.psk-flags", "2");
            if (!added.ok()) throw new IOException("Could not prepare the network: " + added.out());
            run("nmcli", "device", "wifi", "rescan");
            Result up = run("nmcli", "--wait", "25", "connection", "up", PROFILE, "passwd-file", passwords.toString());
            if (!up.ok()) {
                back.close();
                throw new IOException("Could not join the network: " + up.out());
            }
        } finally {
            Files.deleteIfExists(passwords);
        }
        return back;
    }

    private static void leave(String device, String home) throws IOException {
        run("nmcli", "connection", "down", PROFILE);
        run("nmcli", "connection", "delete", PROFILE);
        if (home.isEmpty()) return;
        // NetworkManager usually goes back by itself; help it if it does not.
        long until = System.currentTimeMillis() + BACK_HOME_MS;
        while (System.currentTimeMillis() < until) {
            if (home.equals(activeConnection(device))) return;
            sleep(500);
        }
        run("nmcli", "--wait", "30", "connection", "up", home);
    }

    private static String wifiDevice() throws IOException {
        for (String line : run("nmcli", "-t", "-f", "DEVICE,TYPE", "device").out().split("\n")) {
            if (line.endsWith(":wifi")) return line.substring(0, line.length() - ":wifi".length());
        }
        return null;
    }

    private static String activeConnection(String device) throws IOException {
        String out = run("nmcli", "-t", "-f", "GENERAL.CONNECTION", "device", "show", device).out().strip();
        int colon = out.indexOf(':');
        String name = colon < 0 ? "" : out.substring(colon + 1).strip();
        return name.equals("--") ? "" : name;
    }

    /* --- processes ------------------------------------------------------- */

    private record Result(int exit, String out) {
        boolean ok() {
            return exit == 0;
        }
    }

    private static Result run(String... command) throws IOException {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        process.getOutputStream().close();
        try {
            String out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (!process.waitFor(COMMAND_S, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return new Result(-1, out);
            }
            return new Result(process.exitValue(), out);
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
